package httpapi

import (
	"bytes"
	"context"
	"encoding/json"
	"io"
	"log/slog"
	"net/http"
	"net/http/httptest"
	"sync/atomic"
	"testing"
	"time"

	"github.com/suhas280405/medinexus/services/notifications/internal/contract"
	"github.com/suhas280405/medinexus/services/notifications/internal/store"
	"github.com/suhas280405/medinexus/services/notifications/internal/worker"
)

type countingSender struct {
	count atomic.Int32
}

func (s *countingSender) Send(_ context.Context, _ contract.NotificationRequest) error {
	s.count.Add(1)
	return nil
}

func setupTestServer(t *testing.T) (*httptest.Server, *worker.Dispatcher, *countingSender) {
	t.Helper()
	fs, err := store.NewFileStore(t.TempDir())
	if err != nil {
		t.Fatalf("NewFileStore: %v", err)
	}
	sender := &countingSender{}
	logger := slog.New(slog.NewTextHandler(io.Discard, nil))
	dispatcher, err := worker.NewDispatcher(fs, sender, logger, 2, 16)
	if err != nil {
		t.Fatal(err)
	}
	handler := NewHandler(dispatcher, fs, "test-secret-123456", 2)
	srv := httptest.NewServer(handler.Routes())
	t.Cleanup(func() {
		srv.Close()
		_ = dispatcher.Shutdown(context.Background())
	})
	return srv, dispatcher, sender
}

func TestNotificationsAuthValidationDeliveryAndDeduplication(t *testing.T) {
	srv, _, sender := setupTestServer(t)

	// Health endpoint requires no internal secret
	healthResp, err := http.Get(srv.URL + "/healthz")
	if err != nil || healthResp.StatusCode != http.StatusOK {
		t.Fatalf("expected 200 healthz, got %v %v", healthResp, err)
	}
	_ = healthResp.Body.Close()

	payload := contract.NotificationRequest{
		EventID:          "evt-http-1",
		EventType:        "APPOINTMENT_BOOKED",
		AppointmentID:    12,
		PatientID:        3,
		DoctorID:         4,
		RecipientName:    "Jane Doe",
		DoctorName:       "Dr. House",
		AppointmentStart: "2099-01-01T10:00:00",
		ClinicTimezone:   "UTC",
		CorrelationID:    "corr-http-1",
	}
	raw, _ := json.Marshal(payload)

	// Unauthorized request rejected
	unauthResp, err := http.Post(srv.URL+"/internal/v1/notifications", "application/json", bytes.NewReader(raw))
	if err != nil || unauthResp.StatusCode != http.StatusUnauthorized {
		t.Fatalf("expected 401 unauthorized, got %v %v", unauthResp, err)
	}
	_ = unauthResp.Body.Close()

	// Valid request accepted (202)
	req1, _ := http.NewRequest(http.MethodPost, srv.URL+"/internal/v1/notifications", bytes.NewReader(raw))
	req1.Header.Set("Content-Type", "application/json")
	req1.Header.Set("X-Internal-Secret", "test-secret-123456")
	resp1, err := http.DefaultClient.Do(req1)
	if err != nil || resp1.StatusCode != http.StatusAccepted {
		t.Fatalf("expected 202 accepted, got %v %v", resp1, err)
	}
	_ = resp1.Body.Close()

	// Duplicate retry with same eventId returns 200 deduplicated without double delivery
	req2, _ := http.NewRequest(http.MethodPost, srv.URL+"/internal/v1/notifications", bytes.NewReader(raw))
	req2.Header.Set("Content-Type", "application/json")
	req2.Header.Set("X-Internal-Secret", "test-secret-123456")
	resp2, err := http.DefaultClient.Do(req2)
	if err != nil || resp2.StatusCode != http.StatusOK {
		t.Fatalf("expected 200 deduplicated, got %v %v", resp2, err)
	}
	_ = resp2.Body.Close()

	// Poll status until DELIVERED
	deadline := time.Now().Add(2 * time.Second)
	for time.Now().Before(deadline) {
		getReq, _ := http.NewRequest(http.MethodGet, srv.URL+"/internal/v1/notifications/evt-http-1", nil)
		getReq.Header.Set("X-Internal-Secret", "test-secret-123456")
		getResp, err := http.DefaultClient.Do(getReq)
		if err == nil && getResp.StatusCode == http.StatusOK {
			var body store.Record
			_ = json.NewDecoder(getResp.Body).Decode(&body)
			_ = getResp.Body.Close()
			if body.Status == store.StatusDelivered {
				if sender.count.Load() != 1 {
					t.Fatalf("expected exactly 1 delivery, got %d", sender.count.Load())
				}
				return
			}
		}
		time.Sleep(20 * time.Millisecond)
	}
	t.Fatal("timed out waiting for DELIVERED status")
}
