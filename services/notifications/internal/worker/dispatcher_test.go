package worker

import (
	"context"
	"errors"
	"testing"
	"time"

	"github.com/suhas280405/medinexus/services/notifications/internal/contract"
	"github.com/suhas280405/medinexus/services/notifications/internal/store"
)

type failOnceSender struct {
	calls int
}

func (s *failOnceSender) Send(_ context.Context, _ contract.NotificationRequest) error {
	s.calls++
	if s.calls == 1 {
		return errors.New("temporary failure")
	}
	return nil
}

func TestRecoverQueuedAndRetryFailed(t *testing.T) {
	dir := t.TempDir()
	fs, err := store.NewFileStore(dir)
	if err != nil {
		t.Fatal(err)
	}
	req := contract.NotificationRequest{EventID: "recovery", RecipientName: "Synthetic"}
	if _, _, err := fs.RegisterOrDeduplicate(req); err != nil {
		t.Fatal(err)
	}
	fs, err = store.NewFileStore(dir)
	if err != nil {
		t.Fatal(err)
	}
	dispatcher, err := NewDispatcher(fs, &failOnceSender{}, nil, 1, 1)
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { _ = dispatcher.Shutdown(context.Background()) })
	waitFor := func(status store.Status) {
		t.Helper()
		deadline := time.Now().Add(3 * time.Second)
		for time.Now().Before(deadline) {
			rec, err := fs.Get(req.EventID)
			if err == nil && rec.Status == status {
				return
			}
			time.Sleep(10 * time.Millisecond)
		}
		t.Fatalf("expected %s", status)
	}
	waitFor(store.StatusFailed)
	if _, dup, err := dispatcher.Enqueue(req); err != nil || dup {
		t.Fatalf("failed retry: duplicate=%v error=%v", dup, err)
	}
	waitFor(store.StatusDelivered)
	if rec, dup, err := dispatcher.Enqueue(req); err != nil || !dup || rec.Attempts != 2 {
		t.Fatalf("expected delivered duplicate with two attempts: %+v %v", rec, err)
	}
}
