package config

import (
	"fmt"
	"os"
	"strconv"
	"strings"
	"time"
)

// Config holds validated runtime configuration for the notifications service.
type Config struct {
	Host           string
	Port           int
	InternalSecret string
	DataDir        string
	Workers        int
	QueueCapacity  int
	WriteTimeout   time.Duration
}

// LoadFromEnv loads and validates service settings from environment variables.
func LoadFromEnv() (Config, error) {
	cfg := Config{
		Host:           "127.0.0.1",
		Port:           8090,
		InternalSecret: strings.TrimSpace(os.Getenv("NOTIFICATIONS_INTERNAL_SECRET")),
		DataDir:        "data",
		Workers:        4,
		QueueCapacity:  128,
		WriteTimeout:   5 * time.Second,
	}

	if raw := strings.TrimSpace(os.Getenv("NOTIFICATIONS_PORT")); raw != "" {
		port, err := strconv.Atoi(raw)
		if err != nil || port < 1 || port > 65535 {
			return Config{}, fmt.Errorf("invalid NOTIFICATIONS_PORT %q", raw)
		}
		cfg.Port = port
	}
	if host := strings.TrimSpace(os.Getenv("NOTIFICATIONS_HOST")); host != "" {
		cfg.Host = host
	}
	if len(cfg.InternalSecret) < 12 {
		return Config{}, fmt.Errorf("NOTIFICATIONS_INTERNAL_SECRET must be at least 12 characters")
	}
	if dir := strings.TrimSpace(os.Getenv("NOTIFICATIONS_DATA_DIR")); dir != "" {
		cfg.DataDir = dir
	}
	if raw := strings.TrimSpace(os.Getenv("NOTIFICATIONS_WORKERS")); raw != "" {
		workers, err := strconv.Atoi(raw)
		if err != nil || workers < 1 || workers > 64 {
			return Config{}, fmt.Errorf("invalid NOTIFICATIONS_WORKERS %q", raw)
		}
		cfg.Workers = workers
	}
	if raw := strings.TrimSpace(os.Getenv("NOTIFICATIONS_QUEUE_CAPACITY")); raw != "" {
		capVal, err := strconv.Atoi(raw)
		if err != nil || capVal < 1 || capVal > 4096 {
			return Config{}, fmt.Errorf("invalid NOTIFICATIONS_QUEUE_CAPACITY %q", raw)
		}
		cfg.QueueCapacity = capVal
	}
	return cfg, nil
}
