package contract

import "testing"

func validSample() NotificationRequest {
	return NotificationRequest{
		EventID:          "evt-1001",
		EventType:        "APPOINTMENT_BOOKED",
		AppointmentID:    42,
		PatientID:        10,
		DoctorID:         5,
		RecipientName:    "Jane Doe",
		DoctorName:       "Dr. House",
		AppointmentStart: "2099-01-01T10:00:00",
		ClinicTimezone:   "UTC",
		CorrelationID:    "corr-1001",
	}
}

func TestValidateAcceptsValidContract(t *testing.T) {
	if err := validSample().Validate(); err != nil {
		t.Fatalf("expected valid sample, got %v", err)
	}
}

func TestValidateRejectsInvalidFields(t *testing.T) {
	badEvent := validSample()
	badEvent.EventType = "PAYMENT_CHARGED"
	if err := badEvent.Validate(); err == nil {
		t.Fatal("expected unsupported eventType error")
	}

	missingPatient := validSample()
	missingPatient.PatientID = 0
	if err := missingPatient.Validate(); err == nil {
		t.Fatal("expected invalid patientId error")
	}

	badAppt := validSample()
	badAppt.AppointmentID = 0
	if err := badAppt.Validate(); err == nil {
		t.Fatal("expected invalid appointmentId error")
	}
}
