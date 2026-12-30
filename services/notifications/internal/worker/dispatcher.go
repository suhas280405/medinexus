package worker

import (
	"context"
	"errors"
	"log/slog"
	"sync"
	"time"

	"github.com/suhas280405/medinexus/services/notifications/internal/contract"
	"github.com/suhas280405/medinexus/services/notifications/internal/delivery"
	"github.com/suhas280405/medinexus/services/notifications/internal/store"
)

var (
	ErrQueueFull = errors.New("notification worker queue saturated")
	ErrStopped   = errors.New("dispatcher has stopped")
)

// Dispatcher manages a bounded goroutine worker pool draining queued notifications.
type Dispatcher struct {
	store  store.Store
	sender delivery.Sender
	logger *slog.Logger
	queue  chan contract.NotificationRequest

	mu        sync.Mutex
	ctx       context.Context
	cancel    context.CancelFunc
	closed    bool
	recovered chan struct{}
	wg        sync.WaitGroup
}

func NewDispatcher(store store.Store, sender delivery.Sender, logger *slog.Logger, workers, capacity int) (*Dispatcher, error) {
	backlog, err := store.Queued()
	if err != nil {
		return nil, err
	}
	ctx, cancel := context.WithCancel(context.Background())
	d := &Dispatcher{
		ctx: ctx, cancel: cancel,
		recovered: make(chan struct{}),
		store:     store,
		sender:    sender,
		logger:    logger,
		queue:     make(chan contract.NotificationRequest, capacity),
	}
	for i := 0; i < workers; i++ {
		d.wg.Add(1)
		go d.runWorker()
	}
	// Snapshot before accepting traffic so fresh submissions cannot enter recovery twice.
	if len(backlog) == 0 {
		close(d.recovered)
		return d, nil
	}
	go func() {
		defer close(d.recovered)
		for _, req := range backlog {
			select {
			case d.queue <- req:
			case <-d.ctx.Done():
				return
			}
		}
	}()
	return d, nil
}

func (d *Dispatcher) runWorker() {
	defer d.wg.Done()
	for req := range d.queue {
		sendErr := d.sender.Send(d.ctx, req)
		if sendErr != nil && d.logger != nil {
			d.logger.Warn("notification_delivery_failed", "eventId", req.EventID, "error", sendErr)
		}
		// Retry only the durable status update. Sending again here could duplicate delivery.
		for {
			var err error
			if sendErr == nil {
				err = d.store.MarkDelivered(req.EventID)
			} else {
				err = d.store.MarkFailed(req.EventID, sendErr.Error())
			}
			if err == nil {
				break
			}
			if d.logger != nil {
				d.logger.Error("notification_status_write_failed", "eventId", req.EventID, "error", err)
			}
			select {
			case <-d.ctx.Done():
				return
			case <-time.After(time.Second):
			}
		}
	}
}

func (d *Dispatcher) Enqueue(req contract.NotificationRequest) (store.Record, bool, error) {
	// Serialize admission so a duplicate cannot acknowledge a record that is about
	// to be discarded because the queue is full.
	d.mu.Lock()
	defer d.mu.Unlock()
	if d.closed {
		return store.Record{}, false, ErrStopped
	}
	existing, err := d.store.Get(req.EventID)
	if err != nil && !errors.Is(err, store.ErrNotFound) {
		return store.Record{}, false, err
	}
	if err == nil && existing.Status != store.StatusFailed {
		return existing, true, nil
	}
	select {
	case <-d.recovered:
	default:
		return store.Record{}, false, ErrQueueFull
	}
	if len(d.queue) == cap(d.queue) {
		return store.Record{}, false, ErrQueueFull
	}
	rec, dup, err := d.store.RegisterOrDeduplicate(req)
	if err != nil || dup {
		return rec, dup, err
	}
	d.queue <- req
	return rec, false, nil
}

func (d *Dispatcher) QueueDepth() int {
	return len(d.queue)
}

// Shutdown stops accepting new work and waits for active queued items to finish cleanly.
func (d *Dispatcher) Shutdown(ctx context.Context) error {
	defer d.cancel()
	d.mu.Lock()
	if !d.closed {
		d.closed = true
		go func() {
			<-d.recovered
			close(d.queue)
		}()
	}
	d.mu.Unlock()

	done := make(chan struct{})
	go func() {
		d.wg.Wait()
		close(done)
	}()

	select {
	case <-done:
		return nil
	case <-ctx.Done():
		return ctx.Err()
	}
}
