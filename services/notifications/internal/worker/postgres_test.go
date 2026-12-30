package worker

import (
	"context"
	"crypto/rand"
	"fmt"
	"os"
	"os/exec"
	"sync"
	"sync/atomic"
	"testing"
	"time"

	"github.com/suhas280405/medinexus/services/notifications/internal/contract"
	"github.com/suhas280405/medinexus/services/notifications/internal/store"
)

type countingDelivery struct {
	calls    atomic.Int32
	failNext atomic.Bool
}

func (s *countingDelivery) Send(context.Context, contract.NotificationRequest) error {
	s.calls.Add(1)
	if s.failNext.Swap(false) {
		return fmt.Errorf("synthetic sender failure")
	}
	return nil
}

// Stop the child process after durable admission, before the sender has any effect.
type interruptedDelivery struct{}

func (interruptedDelivery) Send(context.Context, contract.NotificationRequest) error {
	os.Exit(0)
	return nil
}

func TestPostgresRestartAndConcurrentReplay(t *testing.T) {
	if os.Getenv("NOTIFICATIONS_PG_TEST") != "1" {
		t.Skip("requires a disposable local PostgreSQL instance")
	}
	if os.Getenv("SUPABASE_DB_HOST") != "127.0.0.1" || os.Getenv("NOTIFICATIONS_DB_USER") != "medinexus_go" {
		t.Fatal("expected loopback and the restricted notification role")
	}
	pg, err := store.NewPostgresStore()
	if err != nil {
		t.Fatal(err)
	}
	defer pg.Close()
	var id [16]byte
	if _, err := rand.Read(id[:]); err != nil {
		t.Fatal(err)
	}
	req := contract.NotificationRequest{
		EventID: fmt.Sprintf("restart-%x", id), EventType: "APPOINTMENT_BOOKED",
		AppointmentID: 1, PatientID: 1, DoctorID: 1, RecipientName: "Synthetic",
		RecipientEmail: "test@example.org", AppointmentStart: "2099-01-01T10:00:00",
		ClinicTimezone: "UTC", CorrelationID: "restart-test",
	}
	if id := os.Getenv("NOTIFICATIONS_TEST_CHILD_EVENT"); id != "" {
		req.EventID = id
		d, err := NewDispatcher(pg, interruptedDelivery{}, nil, 1, 1)
		if err != nil {
			t.Fatal(err)
		}
		if _, dup, err := d.Enqueue(req); err != nil || dup {
			t.Fatalf("admission: duplicate=%v error=%v", dup, err)
		}
		time.Sleep(10 * time.Second)
		t.Fatal("worker did not start")
	}

	ctx, cancel := context.WithTimeout(context.Background(), 20*time.Second)
	defer cancel()
	child := exec.CommandContext(ctx, os.Args[0], "-test.run=^TestPostgresRestartAndConcurrentReplay$")
	child.Env = append(os.Environ(), "NOTIFICATIONS_TEST_CHILD_EVENT="+req.EventID)
	if err := child.Run(); err != nil {
		t.Fatal(err)
	}
	rec, err := pg.Get(req.EventID)
	if err != nil || rec.Status != store.StatusQueued || rec.Attempts != 0 {
		t.Fatalf("after interruption: status=%s attempts=%d error=%v", rec.Status, rec.Attempts, err)
	}
	sender := &countingDelivery{}
	d, err := NewDispatcher(pg, sender, nil, 4, 16)
	if err != nil {
		t.Fatal(err)
	}
	defer d.Shutdown(ctx)
	replay := func(wantAccepted int32) {
		t.Helper()
		var accepted atomic.Int32
		var wg sync.WaitGroup
		start := make(chan struct{})
		for i := 0; i < 32; i++ {
			wg.Add(1)
			go func() {
				defer wg.Done()
				<-start
				if _, dup, err := d.Enqueue(req); err != nil {
					t.Error(err)
				} else if !dup {
					accepted.Add(1)
				}
			}()
		}
		close(start)
		wg.Wait()
		if accepted.Load() != wantAccepted {
			t.Fatalf("accepted %d, expected %d", accepted.Load(), wantAccepted)
		}
	}
	waitFor := func(status store.Status, attempts int, calls int32) {
		t.Helper()
		for {
			rec, err := pg.Get(req.EventID)
			if err != nil {
				t.Fatal(err)
			}
			if rec.Status == status {
				if rec.Attempts != attempts || sender.calls.Load() != calls {
					t.Fatalf("attempts=%d sends=%d", rec.Attempts, sender.calls.Load())
				}
				return
			}
			if ctx.Err() != nil {
				t.Fatal(ctx.Err())
			}
			time.Sleep(10 * time.Millisecond)
		}
	}
	replay(0)
	waitFor(store.StatusDelivered, 1, 1)
	t.Log("recovered one delivery, deduplicated 32 concurrent submissions")
	req.EventID += "-failed"
	sender.failNext.Store(true)
	if _, dup, err := d.Enqueue(req); err != nil || dup {
		t.Fatalf("admission: duplicate=%v error=%v", dup, err)
	}
	waitFor(store.StatusFailed, 1, 2)
	replay(1)
	waitFor(store.StatusDelivered, 2, 3)
	t.Log("32 concurrent retries of a failed delivery admitted exactly one new attempt")
}
