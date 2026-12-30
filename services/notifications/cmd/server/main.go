package main

import (
	"context"
	"errors"
	"log/slog"
	"net"
	"net/http"
	"os"
	"os/signal"
	"strconv"
	"syscall"
	"time"

	"github.com/suhas280405/medinexus/services/notifications/internal/config"
	"github.com/suhas280405/medinexus/services/notifications/internal/delivery"
	"github.com/suhas280405/medinexus/services/notifications/internal/httpapi"
	"github.com/suhas280405/medinexus/services/notifications/internal/store"
	"github.com/suhas280405/medinexus/services/notifications/internal/worker"
)

func main() {
	logger := slog.New(slog.NewJSONHandler(os.Stdout, &slog.HandlerOptions{Level: slog.LevelInfo}))

	cfg, err := config.LoadFromEnv()
	if err != nil {
		logger.Error("invalid_configuration", "error", err.Error())
		os.Exit(1)
	}

	var records store.Store
	if os.Getenv("SUPABASE_DB_HOST") != "" {
		var pg *store.PostgresStore
		pg, err = store.NewPostgresStore()
		if err == nil {
			defer pg.Close()
			records = pg
		}
	} else {
		records, err = store.NewFileStore(cfg.DataDir)
	}
	if err != nil {
		logger.Error("store_init_failed", "message", "Check database credentials, certificate, network and storage configuration")
		os.Exit(1)
	}

	sender := &delivery.LogSinkSender{Logger: logger}
	dispatcher, err := worker.NewDispatcher(records, sender, logger, cfg.Workers, cfg.QueueCapacity)
	if err != nil {
		logger.Error("store_recovery_failed", "message", "Check notification schema and permissions")
		os.Exit(1)
	}
	handler := httpapi.NewHandler(dispatcher, records, cfg.InternalSecret, cfg.Workers)

	srv := &http.Server{
		Addr:              net.JoinHostPort(cfg.Host, strconv.Itoa(cfg.Port)),
		Handler:           handler.Routes(),
		ReadHeaderTimeout: 3 * time.Second,
		ReadTimeout:       5 * time.Second,
		WriteTimeout:      cfg.WriteTimeout,
		IdleTimeout:       30 * time.Second,
	}

	sigCtx, stop := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
	defer stop()

	go func() {
		logger.Info("notifications_service_started", "port", cfg.Port, "workers", cfg.Workers)
		if err := srv.ListenAndServe(); err != nil && !errors.Is(err, http.ErrServerClosed) {
			logger.Error("http_server_failed", "error", err.Error())
			stop()
		}
	}()

	<-sigCtx.Done()
	logger.Info("notifications_service_shutting_down")

	shutdownCtx, cancel := context.WithTimeout(context.Background(), 10*time.Second)
	defer cancel()
	if err := srv.Shutdown(shutdownCtx); err != nil {
		logger.Error("http_shutdown_failed", "error", err)
	}
	if err := dispatcher.Shutdown(shutdownCtx); err != nil {
		logger.Error("worker_shutdown_failed", "error", err)
	}
	logger.Info("notifications_service_stopped")
}
