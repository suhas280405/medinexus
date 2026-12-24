package com.mediway.backend.identity;

import com.mediway.backend.entity.Doctor;
import com.mediway.backend.entity.User;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.LocalDateTime;

public final class IdentityDtos {
    private IdentityDtos() { }

    public record RegistrationRequest(
            @NotBlank @Size(max = 100) String fullName,
            @NotBlank @Email String email,
            @NotBlank @Size(min = 8, max = 72) String password,
            @Size(max = 20) String phone) { }

    public record LoginRequest(
            @NotBlank @Email String email,
            @NotBlank String password) { }

    public record PasswordChangeRequest(
            @NotBlank String currentPassword,
            @NotBlank @Size(min = 8, max = 72) String newPassword) { }

    public record AuthUserResponse(
            boolean success,
            Long userId,
            Long id,
            Long accountId,
            String name,
            String fullName,
            String email,
            String role) {
        public static AuthUserResponse from(AccountPrincipal principal, String name) {
            Long effectiveId = principal.profileId() == null ? principal.accountId() : principal.profileId();
            return new AuthUserResponse(
                    true,
                    effectiveId,
                    effectiveId,
                    principal.accountId(),
                    name,
                    name,
                    principal.email(),
                    principal.role().name());
        }
    }

    public record DoctorSummaryResponse(
            Long id,
            Long doctorId,
            String name,
            String specialization,
            Boolean available,
            int consultationFee) {
        public static DoctorSummaryResponse from(Doctor doctor) {
            return new DoctorSummaryResponse(
                    doctor.getId(),
                    doctor.getId(),
                    doctor.getName(),
                    doctor.getSpecialization(),
                    doctor.getAvailable(),
                    500);
        }
    }

    public record AccountSummaryResponse(
            Long id,
            Long accountId,
            Long profileId,
            String name,
            String email,
            Account.Role role,
            boolean enabled) {
        public static AccountSummaryResponse from(Account account) {
            return new AccountSummaryResponse(
                    account.getId(),
                    account.getId(),
                    account.getProfileId(),
                    account.getName(),
                    account.getEmail(),
                    account.getRole(),
                    account.isEnabled());
        }
    }

    public record ProvisionAccountRequest(
            @Size(max = 100) String name,
            @Size(max = 100) String fullName,
            @NotBlank @Email String email,
            @NotBlank @Size(min = 8, max = 72) String password,
            Account.Role role,
            @Size(max = 100) String specialization) { }

    public record PatientProfileResponse(
            Long id,
            String name,
            String email,
            String phone,
            LocalDate dateOfBirth,
            String gender,
            String bloodType,
            String profilePicture,
            String address,
            String emergencyContact,
            String emergencyPhone,
            String allergies,
            String medications,
            String qrCode,
            User.Role role,
            LocalDateTime createdAt) {
        public static PatientProfileResponse from(User user) {
            return new PatientProfileResponse(
                    user.getId(),
                    user.getName(),
                    user.getEmail(),
                    user.getPhone(),
                    user.getDateOfBirth(),
                    user.getGender(),
                    user.getBloodType(),
                    user.getProfilePicture(),
                    user.getAddress(),
                    user.getEmergencyContact(),
                    user.getEmergencyPhone(),
                    user.getAllergies(),
                    user.getMedications(),
                    user.getQrCode(),
                    user.getRole(),
                    user.getCreatedAt());
        }
    }

    public record UpdateProfileRequest(
            @Size(max = 100) String name,
            @Size(max = 20) String phone,
            @Size(max = 500) String address,
            @Size(max = 10) String gender,
            @Size(max = 5) String bloodType,
            String allergies,
            String medications,
            @Size(max = 100) String emergencyContact,
            @Size(max = 20) String emergencyPhone,
            @Size(max = 500) String profilePicture,
            String dateOfBirth) { }

    public record QrCodeResponse(
            String qrCodeImage,
            String patientId,
            String patientName) { }
}
