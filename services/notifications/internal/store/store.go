package store

import (
	"encoding/json"
	"errors"
	"os"
	"path/filepath"
	"sort"
	"sync"
	"time"

	"github.com/suhas280405/medinexus/services/notifications/internal/contract"
)

type Status string

const (
	StatusQueued    Status = "QUEUED"
	StatusDelivered Status = "DELIVERED"
	StatusFailed    Status = "FAILED"
)

type Record struct {
	EventID          string    `json:"eventId"`
	EventType        string    `json:"eventType"`
	AppointmentID    int64     `json:"appointmentId"`
	PatientID        int64     `json:"patientId"`
	DoctorID         int64     `json:"doctorId"`
	RecipientName    string    `json:"recipientName"`
	DoctorName       string    `json:"doctorName"`
	RecipientEmail   string    `json:"recipientEmail,omitempty"`
	AppointmentStart string    `json:"appointmentStart"`
	ClinicTimezone   string    `json:"clinicTimezone"`
	CorrelationID    string    `json:"correlationId"`
	Status           Status    `json:"status"`
	Attempts         int       `json:"attempts"`
	LastError        string    `json:"lastError,omitempty"`
	CreatedAt        time.Time `json:"createdAt"`
	UpdatedAt        time.Time `json:"updatedAt"`
}

type Stats struct {
	Stalled             int
	OldestQueuedSeconds int64
	Total               int `json:"total"`
	Queued              int `json:"queued"`
	Delivered           int `json:"delivered"`
	Failed              int `json:"failed"`
}

// A replay resets UpdatedAt, so only the current queue wait counts.
const StallThreshold = 2 * time.Minute

var ErrNotFound = errors.New("notification record not found")

type Store interface {
	Recent(role string, profileID int64) ([]Record, error)
	RegisterOrDeduplicate(contract.NotificationRequest) (Record, bool, error)
	Queued() ([]contract.NotificationRequest, error)
	MarkDelivered(string) error
	MarkFailed(string, string) error
	Get(string) (Record, error)
	Stats() (Stats, error)
}

const recentLimit = 5

// FileStore persists Go-owned notification delivery state and deduplication keys
// independently of Spring Boot's MySQL schema.
type FileStore struct {
	mu       sync.Mutex
	filePath string
	records  map[string]Record
}

func NewFileStore(dataDir string) (*FileStore, error) {
	if err := os.MkdirAll(dataDir, 0o750); err != nil {
		return nil, err
	}
	fs := &FileStore{
		filePath: filepath.Join(dataDir, "notifications-store.json"),
		records:  make(map[string]Record),
	}
	if err := fs.load(); err != nil {
		return nil, err
	}
	return fs, nil
}

func (s *FileStore) load() error {
	raw, err := os.ReadFile(s.filePath)
	if errors.Is(err, os.ErrNotExist) {
		return nil
	}
	if err != nil {
		return err
	}
	if len(raw) == 0 {
		return errors.New("empty notification store")
	}
	var loaded map[string]Record
	if err := json.Unmarshal(raw, &loaded); err != nil {
		return err
	}
	if loaded != nil {
		s.records = loaded
	}
	return nil
}

func (s *FileStore) persistLocked() error {
	encoded, err := json.MarshalIndent(s.records, "", "  ")
	if err != nil {
		return err
	}
	tmpPath := s.filePath + ".tmp"
	file, err := os.OpenFile(tmpPath, os.O_CREATE|os.O_TRUNC|os.O_WRONLY, 0o600)
	if err != nil {
		return err
	}
	if _, err = file.Write(encoded); err == nil {
		err = file.Sync()
	}
	closeErr := file.Close()
	if err != nil {
		return err
	}
	if closeErr != nil {
		return closeErr
	}
	return os.Rename(tmpPath, s.filePath)
}

func (s *FileStore) RegisterOrDeduplicate(req contract.NotificationRequest) (Record, bool, error) {
	s.mu.Lock()
	defer s.mu.Unlock()

	previous, exists := s.records[req.EventID]
	if exists && previous.Status != StatusFailed {
		return previous, true, nil
	}
	now := time.Now().UTC()
	rec := Record{
		EventID:          req.EventID,
		EventType:        req.EventType,
		AppointmentID:    req.AppointmentID,
		PatientID:        req.PatientID,
		DoctorID:         req.DoctorID,
		RecipientName:    req.RecipientName,
		DoctorName:       req.DoctorName,
		AppointmentStart: req.AppointmentStart,
		ClinicTimezone:   req.ClinicTimezone,
		CorrelationID:    req.CorrelationID,
		Status:           StatusQueued,
		Attempts:         0,
		CreatedAt:        now,
		UpdatedAt:        now,
	}
	if exists {
		rec.CreatedAt = previous.CreatedAt
		rec.Attempts = previous.Attempts
	}
	s.records[req.EventID] = rec
	if err := s.persistLocked(); err != nil {
		if exists {
			s.records[req.EventID] = previous
		} else {
			delete(s.records, req.EventID)
		}
		return Record{}, false, err
	}
	return rec, false, nil
}

// Queued returns a startup snapshot in original admission order.
func (s *FileStore) Queued() ([]contract.NotificationRequest, error) {
	s.mu.Lock()
	defer s.mu.Unlock()
	var queued []Record
	for _, rec := range s.records {
		if rec.Status == StatusQueued {
			queued = append(queued, rec)
		}
	}
	sort.Slice(queued, func(i, j int) bool {
		return queued[i].CreatedAt.Before(queued[j].CreatedAt)
	})
	requests := make([]contract.NotificationRequest, 0, len(queued))
	for _, rec := range queued {
		requests = append(requests, contract.NotificationRequest{
			EventID: rec.EventID, EventType: rec.EventType, AppointmentID: rec.AppointmentID,
			PatientID: rec.PatientID, DoctorID: rec.DoctorID,
			RecipientName: rec.RecipientName, DoctorName: rec.DoctorName,
			AppointmentStart: rec.AppointmentStart, ClinicTimezone: rec.ClinicTimezone,
			CorrelationID: rec.CorrelationID,
		})
	}
	return requests, nil
}

func (s *FileStore) MarkDelivered(eventID string) error {
	return s.finish(eventID, StatusDelivered, "")
}

func (s *FileStore) MarkFailed(eventID, reason string) error {
	return s.finish(eventID, StatusFailed, reason)
}

func (s *FileStore) finish(eventID string, status Status, reason string) error {
	s.mu.Lock()
	defer s.mu.Unlock()
	previous, ok := s.records[eventID]
	if !ok {
		return ErrNotFound
	}
	rec := previous
	rec.Status = status
	rec.Attempts++
	rec.LastError = reason
	rec.UpdatedAt = time.Now().UTC()
	s.records[eventID] = rec
	if err := s.persistLocked(); err != nil {
		s.records[eventID] = previous
		return err
	}
	return nil
}

func (s *FileStore) Get(eventID string) (Record, error) {
	s.mu.Lock()
	defer s.mu.Unlock()

	rec, ok := s.records[eventID]
	if !ok {
		return Record{}, ErrNotFound
	}
	return rec, nil
}

func (s *FileStore) Recent(role string, profileID int64) ([]Record, error) {
	s.mu.Lock()
	defer s.mu.Unlock()
	var records []Record
	for _, rec := range s.records {
		if rec.Status == StatusDelivered &&
			((role == "PATIENT" && rec.PatientID == profileID) || (role == "DOCTOR" && rec.DoctorID == profileID)) {
			records = append(records, rec)
		}
	}
	sort.Slice(records, func(i, j int) bool {
		if records[i].CreatedAt.Equal(records[j].CreatedAt) {
			return records[i].EventID > records[j].EventID
		}
		return records[i].CreatedAt.After(records[j].CreatedAt)
	})
	return records[:min(len(records), recentLimit)], nil
}

func (s *FileStore) Stats() (Stats, error) {
	s.mu.Lock()
	defer s.mu.Unlock()

	var stats Stats
	stats.Total = len(s.records)
	now := time.Now()
	for _, r := range s.records {
		switch r.Status {
		case StatusQueued:
			stats.Queued++
			age := now.Sub(r.UpdatedAt)
			if age >= StallThreshold {
				stats.Stalled++
			}
			stats.OldestQueuedSeconds = max(stats.OldestQueuedSeconds, int64(age/time.Second))
		case StatusDelivered:
			stats.Delivered++
		case StatusFailed:
			stats.Failed++
		}
	}
	return stats, nil
}
