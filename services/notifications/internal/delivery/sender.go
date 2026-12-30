package delivery

import (
	"context"
	"log/slog"

	"github.com/suhas280405/medinexus/services/notifications/internal/contract"
)

// Sender delivers an appointment notification to an external channel or local sink.
type Sender interface {
	Send(ctx context.Context, req contract.NotificationRequest) error
}

// LogSinkSender records delivery metadata. The durable DELIVERED record supplies the in-app update.
type LogSinkSender struct {
	Logger *slog.Logger
}

func (s *LogSinkSender) Send(ctx context.Context, req contract.NotificationRequest) error {
	if err := ctx.Err(); err != nil {
		return err
	}
	if s.Logger != nil {
		s.Logger.Info("notification_delivered",
			"eventId", req.EventID,
			"eventType", req.EventType,
			"appointmentId", req.AppointmentID,
			"clinicTimezone", req.ClinicTimezone,
			"correlationId", req.CorrelationID,
		)
	}
	return nil
}
