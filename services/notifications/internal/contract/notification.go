package contract

import (
	"fmt"
	"strings"
)

// NotificationRequest mirrors Spring Boot's NotificationContract JSON payload.
// Clinical fields (notes, diagnoses, prescriptions) are strictly excluded.
type NotificationRequest struct {
	EventID          string `json:"eventId"`
	EventType        string `json:"eventType"`
	AppointmentID    int64  `json:"appointmentId"`
	PatientID        int64  `json:"patientId"`
	DoctorID         int64  `json:"doctorId"`
	RecipientEmail   string `json:"recipientEmail,omitempty"`
	RecipientName    string `json:"recipientName"`
	DoctorName       string `json:"doctorName"`
	AppointmentStart string `json:"appointmentStart"`
	ClinicTimezone   string `json:"clinicTimezone"`
	CorrelationID    string `json:"correlationId"`
}

var allowedEvents = map[string]bool{
	"APPOINTMENT_BOOKED":      true,
	"APPOINTMENT_RESCHEDULED": true,
	"APPOINTMENT_CANCELLED":   true,
}

// Validate verifies required fields and contract invariants.
func (r NotificationRequest) Validate() error {
	if strings.TrimSpace(r.EventID) == "" || len(r.EventID) > 64 {
		return fmt.Errorf("eventId is required (max 64 chars)")
	}
	if !allowedEvents[strings.TrimSpace(r.EventType)] {
		return fmt.Errorf("unsupported eventType %q", r.EventType)
	}
	if r.AppointmentID <= 0 {
		return fmt.Errorf("appointmentId must be positive")
	}
	if r.PatientID <= 0 || r.DoctorID <= 0 {
		return fmt.Errorf("patientId and doctorId must be positive")
	}
	if strings.TrimSpace(r.RecipientName) == "" {
		return fmt.Errorf("recipientName is required")
	}
	if strings.TrimSpace(r.AppointmentStart) == "" {
		return fmt.Errorf("appointmentStart is required")
	}
	if strings.TrimSpace(r.CorrelationID) == "" {
		return fmt.Errorf("correlationId is required")
	}
	return nil
}
