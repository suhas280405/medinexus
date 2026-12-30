package store

import (
	"context"
	"database/sql"
	"encoding/json"
	"errors"
	"net"
	"net/url"
	"os"
	"strconv"
	"time"

	"github.com/jackc/pgx/v5"
	"github.com/jackc/pgx/v5/stdlib"
	"github.com/suhas280405/medinexus/services/notifications/internal/contract"
)

type PostgresStore struct {
	db *sql.DB
}

func NewPostgresStore() (*PostgresStore, error) {
	host := os.Getenv("SUPABASE_DB_HOST")
	user := os.Getenv("NOTIFICATIONS_DB_USER")
	password := os.Getenv("NOTIFICATIONS_DB_PASSWORD")
	if host == "" || user == "" || password == "" {
		return nil, errors.New("missing notification database settings")
	}
	mode := "verify-full"
	if host == "127.0.0.1" && os.Getenv("NOTIFICATIONS_DB_SSLMODE") == "disable" {
		mode = "disable"
	} else if os.Getenv("SUPABASE_CA_CERT") == "" {
		return nil, errors.New("SUPABASE_CA_CERT required")
	}
	port := os.Getenv("SUPABASE_DB_PORT")
	if port == "" {
		port = "5432"
	}
	name := os.Getenv("SUPABASE_DB_NAME")
	if name == "" {
		name = "postgres"
	}
	address := url.URL{Scheme: "postgresql", Host: net.JoinHostPort(host, port), Path: "/" + name}
	params := url.Values{"sslmode": {mode}, "connect_timeout": {"5"}}
	if mode == "verify-full" {
		params.Set("sslrootcert", os.Getenv("SUPABASE_CA_CERT"))
	}
	address.RawQuery = params.Encode()
	config, err := pgx.ParseConfig(address.String())
	if err != nil {
		return nil, err
	}
	config.User, config.Password = user, password
	db := stdlib.OpenDB(*config)
	db.SetMaxOpenConns(3)
	db.SetMaxIdleConns(1)
	ctx, cancel := context.WithTimeout(context.Background(), 10*time.Second)
	defer cancel()
	if err := db.PingContext(ctx); err != nil {
		db.Close()
		return nil, err
	}
	return &PostgresStore{db: db}, nil
}

func (s *PostgresStore) Close() error { return s.db.Close() }

const fields = "payload, status, attempts, last_error, created_at, updated_at"

func readRecord(row *sql.Row) (Record, error) {
	var rec Record
	var payload []byte
	err := row.Scan(&payload, &rec.Status, &rec.Attempts, &rec.LastError, &rec.CreatedAt, &rec.UpdatedAt)
	if errors.Is(err, sql.ErrNoRows) {
		return Record{}, ErrNotFound
	}
	if err != nil {
		return Record{}, err
	}
	err = json.Unmarshal(payload, &rec)
	return rec, err
}

func (s *PostgresStore) RegisterOrDeduplicate(req contract.NotificationRequest) (Record, bool, error) {
	req.RecipientEmail = ""
	payload, err := json.Marshal(req)
	if err != nil {
		return Record{}, false, err
	}
	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()
	row := s.db.QueryRowContext(ctx, `
		INSERT INTO medinexus_notifications.deliveries (event_id, payload)
		VALUES ($1, $2)
		ON CONFLICT (event_id) DO UPDATE SET payload = EXCLUDED.payload,
			status = 'QUEUED', last_error = '', updated_at = now()
		WHERE deliveries.status = 'FAILED'
		RETURNING `+fields, req.EventID, payload)
	rec, err := readRecord(row)
	if errors.Is(err, ErrNotFound) {
		rec, err = s.Get(req.EventID)
		return rec, true, err
	}
	return rec, false, err
}

func (s *PostgresStore) Get(eventID string) (Record, error) {
	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()
	return readRecord(s.db.QueryRowContext(ctx, "SELECT "+fields+" FROM medinexus_notifications.deliveries WHERE event_id=$1", eventID))
}

func (s *PostgresStore) Recent(role string, profileID int64) ([]Record, error) {
	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()
	rows, err := s.db.QueryContext(ctx, `
		SELECT payload FROM medinexus_notifications.deliveries
		WHERE status = 'DELIVERED' AND
			(($1 = 'PATIENT' AND payload->>'patientId' = $2) OR
			 ($1 = 'DOCTOR' AND payload->>'doctorId' = $2))
		ORDER BY created_at DESC, event_id DESC LIMIT $3`, role, strconv.FormatInt(profileID, 10), recentLimit)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	var records []Record
	for rows.Next() {
		var payload []byte
		var rec Record
		if err := rows.Scan(&payload); err != nil {
			return nil, err
		}
		if err := json.Unmarshal(payload, &rec); err != nil {
			return nil, err
		}
		records = append(records, rec)
	}
	return records, rows.Err()
}

func (s *PostgresStore) Queued() ([]contract.NotificationRequest, error) {
	ctx, cancel := context.WithTimeout(context.Background(), 15*time.Second)
	defer cancel()
	rows, err := s.db.QueryContext(ctx, "SELECT payload FROM medinexus_notifications.deliveries WHERE status='QUEUED' ORDER BY created_at, event_id")
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	var backlog []contract.NotificationRequest
	for rows.Next() {
		var payload []byte
		var req contract.NotificationRequest
		if err := rows.Scan(&payload); err != nil {
			return nil, err
		}
		if err := json.Unmarshal(payload, &req); err != nil {
			return nil, err
		}
		req.RecipientEmail = ""
		backlog = append(backlog, req)
	}
	return backlog, rows.Err()
}

func (s *PostgresStore) MarkDelivered(id string) error {
	return s.finish(id, StatusDelivered, "")
}

func (s *PostgresStore) MarkFailed(id, reason string) error {
	return s.finish(id, StatusFailed, reason)
}

func (s *PostgresStore) finish(id string, status Status, reason string) error {
	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()
	_, err := s.db.ExecContext(ctx, `UPDATE medinexus_notifications.deliveries
		SET status=$2, attempts=attempts+1, last_error=$3, updated_at=now()
		WHERE event_id=$1 AND status='QUEUED'`, id, status, reason)
	return err
}

func (s *PostgresStore) Stats() (Stats, error) {
	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()
	var stats Stats
	err := s.db.QueryRowContext(ctx, `SELECT count(*), count(*) FILTER (WHERE status='QUEUED'),
		count(*) FILTER (WHERE status='DELIVERED'), count(*) FILTER (WHERE status='FAILED'),
		count(*) FILTER (WHERE status='QUEUED' AND updated_at <= now() - $1 * interval '1 second'),
		COALESCE(GREATEST(0, floor(extract(epoch FROM now() - min(updated_at) FILTER (WHERE status='QUEUED')))), 0)::bigint
		FROM medinexus_notifications.deliveries`, int64(StallThreshold/time.Second)).
		Scan(&stats.Total, &stats.Queued, &stats.Delivered, &stats.Failed, &stats.Stalled, &stats.OldestQueuedSeconds)
	return stats, err
}
