package store

import (
	"testing"
	"time"

	"github.com/suhas280405/medinexus/services/notifications/internal/contract"
)

func TestQueueAgeResetsOnReplay(t *testing.T) {
	fs, err := NewFileStore(t.TempDir())
	if err != nil {
		t.Fatal(err)
	}
	req := contract.NotificationRequest{EventID: "stalled"}
	if _, _, err := fs.RegisterOrDeduplicate(req); err != nil {
		t.Fatal(err)
	}
	record := fs.records[req.EventID]
	record.UpdatedAt = time.Now().Add(-3 * time.Minute)
	fs.records[req.EventID] = record
	stats, err := fs.Stats()
	if err != nil || stats.Stalled != 1 || stats.OldestQueuedSeconds < 180 {
		t.Fatalf("stalled: %+v %v", stats, err)
	}
	if err := fs.MarkFailed(req.EventID, "synthetic failure"); err != nil {
		t.Fatal(err)
	}
	if _, _, err := fs.RegisterOrDeduplicate(req); err != nil {
		t.Fatal(err)
	}
	stats, err = fs.Stats()
	if err != nil || stats.Stalled != 0 || stats.Queued != 1 || stats.OldestQueuedSeconds >= 120 {
		t.Fatalf("replayed: %+v %v", stats, err)
	}
}

func TestFileStoreDeduplicatesAndPersistsAcrossReload(t *testing.T) {
	dir := t.TempDir()
	fs, err := NewFileStore(dir)
	if err != nil {
		t.Fatalf("NewFileStore failed: %v", err)
	}

	req := contract.NotificationRequest{
		EventID:          "evt-store-1",
		EventType:        "APPOINTMENT_BOOKED",
		AppointmentID:    77,
		RecipientEmail:   "jane@example.org",
		RecipientName:    "Jane",
		AppointmentStart: "2099-01-01T10:00:00",
		ClinicTimezone:   "UTC",
		CorrelationID:    "corr-1",
	}

	rec, dup, err := fs.RegisterOrDeduplicate(req)
	if err != nil || dup {
		t.Fatalf("expected fresh registration, dup=%v err=%v", dup, err)
	}
	if rec.Status != StatusQueued {
		t.Fatalf("expected QUEUED, got %s", rec.Status)
	}

	if err := fs.MarkDelivered("evt-store-1"); err != nil {
		t.Fatalf("MarkDelivered failed: %v", err)
	}

	_, dup2, err := fs.RegisterOrDeduplicate(req)
	if err != nil || !dup2 {
		t.Fatalf("expected duplicate detection, dup=%v err=%v", dup2, err)
	}

	reloaded, err := NewFileStore(dir)
	if err != nil {
		t.Fatalf("reload failed: %v", err)
	}
	got, err := reloaded.Get("evt-store-1")
	if err != nil {
		t.Fatalf("Get after reload failed: %v", err)
	}
	if got.Status != StatusDelivered || got.Attempts != 1 {
		t.Fatalf("unexpected reloaded state: %+v", got)
	}
}
