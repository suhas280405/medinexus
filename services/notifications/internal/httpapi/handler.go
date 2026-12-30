package httpapi

import (
	"crypto/subtle"
	"encoding/json"
	"errors"
	"io"
	"net/http"
	"strconv"
	"strings"
	"time"

	"github.com/suhas280405/medinexus/services/notifications/internal/contract"
	"github.com/suhas280405/medinexus/services/notifications/internal/store"
	"github.com/suhas280405/medinexus/services/notifications/internal/worker"
)

const maxRequestBytes = 64 * 1024

type Handler struct {
	dispatcher     *worker.Dispatcher
	store          store.Store
	internalSecret string
	workerCount    int
}

func NewHandler(dispatcher *worker.Dispatcher, store store.Store, internalSecret string, workerCount int) *Handler {
	return &Handler{
		dispatcher:     dispatcher,
		store:          store,
		internalSecret: internalSecret,
		workerCount:    workerCount,
	}
}

func (h *Handler) Routes() http.Handler {
	mux := http.NewServeMux()
	mux.HandleFunc("GET /healthz", h.handleHealth)
	mux.HandleFunc("POST /internal/v1/notifications", h.requireInternalAuth(h.handleCreateNotification))
	mux.HandleFunc("GET /internal/v1/notifications/stats", h.requireInternalAuth(h.handleStats))
	mux.HandleFunc("GET /internal/v1/notifications/recent", h.requireInternalAuth(h.handleRecent))
	mux.HandleFunc("GET /internal/v1/notifications/{eventId}", h.requireInternalAuth(h.handleGetNotification))
	return mux
}

func (h *Handler) requireInternalAuth(next http.HandlerFunc) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		supplied := r.Header.Get("X-Internal-Secret")
		if len(supplied) == 0 || subtle.ConstantTimeCompare([]byte(supplied), []byte(h.internalSecret)) != 1 {
			writeJSON(w, http.StatusUnauthorized, map[string]string{"message": "Unauthorized"})
			return
		}
		next(w, r)
	}
}

func (h *Handler) handleHealth(w http.ResponseWriter, _ *http.Request) {
	writeJSON(w, http.StatusOK, map[string]any{
		"status":     "ok",
		"service":    "notifications",
		"workers":    h.workerCount,
		"queueDepth": h.dispatcher.QueueDepth(),
	})
}

func (h *Handler) handleCreateNotification(w http.ResponseWriter, r *http.Request) {
	r.Body = http.MaxBytesReader(w, r.Body, maxRequestBytes)
	defer r.Body.Close()

	var req contract.NotificationRequest
	dec := json.NewDecoder(r.Body)
	dec.DisallowUnknownFields()
	if err := dec.Decode(&req); err != nil {
		var maxErr *http.MaxBytesError
		if errors.As(err, &maxErr) {
			writeJSON(w, http.StatusRequestEntityTooLarge, map[string]string{"message": "Payload too large"})
			return
		}
		if errors.Is(err, io.EOF) {
			writeJSON(w, http.StatusBadRequest, map[string]string{"message": "Empty request body"})
			return
		}
		writeJSON(w, http.StatusBadRequest, map[string]string{"message": "Malformed JSON payload"})
		return
	}

	if err := req.Validate(); err != nil {
		writeJSON(w, http.StatusBadRequest, map[string]string{"message": err.Error()})
		return
	}

	rec, duplicate, err := h.dispatcher.Enqueue(req)
	if err != nil {
		if errors.Is(err, worker.ErrQueueFull) || errors.Is(err, worker.ErrStopped) {
			writeJSON(w, http.StatusServiceUnavailable, map[string]string{"message": err.Error()})
			return
		}
		writeJSON(w, http.StatusInternalServerError, map[string]string{"message": "Failed to record notification"})
		return
	}

	status := http.StatusAccepted
	if duplicate {
		status = http.StatusOK
	}
	writeJSON(w, status, map[string]any{
		"accepted":     true,
		"deduplicated": duplicate,
		"eventId":      rec.EventID,
		"status":       rec.Status,
	})
}

func (h *Handler) handleGetNotification(w http.ResponseWriter, r *http.Request) {
	eventID := strings.TrimSpace(r.PathValue("eventId"))
	if eventID == "" {
		writeJSON(w, http.StatusBadRequest, map[string]string{"message": "eventId is required"})
		return
	}
	rec, err := h.store.Get(eventID)
	if errors.Is(err, store.ErrNotFound) {
		writeJSON(w, http.StatusNotFound, map[string]string{"message": "Notification not found"})
		return
	}
	if err != nil {
		writeJSON(w, http.StatusInternalServerError, map[string]string{"message": "Store read error"})
		return
	}
	writeJSON(w, http.StatusOK, rec)
}

type appointmentUpdate struct {
	EventID          string `json:"eventId"`
	Message          string `json:"message"`
	AppointmentStart string `json:"appointmentStart"`
	ClinicTimezone   string `json:"clinicTimezone"`
}

func (h *Handler) handleRecent(w http.ResponseWriter, r *http.Request) {
	role := r.URL.Query().Get("role")
	id, err := strconv.ParseInt(r.URL.Query().Get("profileId"), 10, 64)
	if err != nil || id <= 0 || (role != "PATIENT" && role != "DOCTOR") {
		writeJSON(w, http.StatusBadRequest, map[string]string{"message": "Invalid profile"})
		return
	}
	records, err := h.store.Recent(role, id)
	if err != nil {
		writeJSON(w, http.StatusServiceUnavailable, map[string]string{"message": "Store unavailable"})
		return
	}
	updates := make([]appointmentUpdate, 0, len(records))
	for _, rec := range records {
		action := strings.ToLower(strings.TrimPrefix(rec.EventType, "APPOINTMENT_"))
		name := rec.DoctorName
		if role == "DOCTOR" {
			name = rec.RecipientName
		}
		message := "Appointment " + action
		if name != "" {
			message += " with " + name
		}
		updates = append(updates, appointmentUpdate{
			EventID: rec.EventID, Message: message,
			AppointmentStart: rec.AppointmentStart, ClinicTimezone: rec.ClinicTimezone,
		})
	}
	w.Header().Set("Cache-Control", "no-store")
	writeJSON(w, http.StatusOK, updates)
}

func (h *Handler) handleStats(w http.ResponseWriter, _ *http.Request) {
	stats, err := h.store.Stats()
	if err != nil {
		writeJSON(w, http.StatusServiceUnavailable, map[string]string{"message": "Store unavailable"})
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"total":                 stats.Total,
		"queued":                stats.Queued,
		"delivered":             stats.Delivered,
		"failed":                stats.Failed,
		"stalled":               stats.Stalled,
		"oldestQueuedSeconds":   stats.OldestQueuedSeconds,
		"stallThresholdSeconds": int64(store.StallThreshold / time.Second),
		"queueDepth":            h.dispatcher.QueueDepth(),
	})
}

func writeJSON(w http.ResponseWriter, status int, payload any) {
	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(status)
	_ = json.NewEncoder(w).Encode(payload)
}
