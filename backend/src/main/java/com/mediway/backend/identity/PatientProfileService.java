package com.mediway.backend.identity;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.qrcode.QRCodeWriter;
import com.mediway.backend.entity.User;
import com.mediway.backend.identity.IdentityDtos.PatientProfileResponse;
import com.mediway.backend.identity.IdentityDtos.QrCodeResponse;
import com.mediway.backend.identity.IdentityDtos.UpdateProfileRequest;
import com.mediway.backend.repository.UserRepository;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import javax.imageio.ImageIO;
import org.springframework.web.multipart.MultipartFile;
import java.time.LocalDate;
import java.util.Base64;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PatientProfileService {
    private final UserRepository patients;
    private final AccountRepository accounts;

    public PatientProfileService(UserRepository patients, AccountRepository accounts) {
        this.patients = patients;
        this.accounts = accounts;
    }

    @Transactional(readOnly = true)
    public PatientProfileResponse getProfile(AccountPrincipal principal) {
        return PatientProfileResponse.from(loadPatient(principal));
    }

    @Transactional
    public PatientProfileResponse updateProfile(AccountPrincipal principal, UpdateProfileRequest input) {
        User user = loadPatient(principal);
        if (input.name() != null) {
            if (input.name().isBlank() || input.name().length() > 100) {
                throw new IllegalArgumentException("Invalid name");
            }
            String trimmed = input.name().trim();
            user.setName(trimmed);
            Account account = accounts.findById(principal.accountId()).orElseThrow();
            account.rename(trimmed);
            accounts.save(account);
        }
        if (input.phone() != null) user.setPhone(input.phone());
        if (input.address() != null) user.setAddress(input.address());
        if (input.gender() != null) user.setGender(input.gender());
        if (input.bloodType() != null) user.setBloodType(input.bloodType());
        if (input.allergies() != null) user.setAllergies(input.allergies());
        if (input.medications() != null) user.setMedications(input.medications());
        if (input.emergencyContact() != null) user.setEmergencyContact(input.emergencyContact());
        if (input.emergencyPhone() != null) user.setEmergencyPhone(input.emergencyPhone());
        if (input.profilePicture() != null) user.setProfilePicture(input.profilePicture());
        if (input.dateOfBirth() != null && !input.dateOfBirth().isBlank()) {
            user.setDateOfBirth(LocalDate.parse(input.dateOfBirth()));
        }
        return PatientProfileResponse.from(patients.save(user));
    }

    @Transactional
    public PatientProfileResponse updatePicture(AccountPrincipal principal, MultipartFile picture) {
        if (picture.isEmpty() || picture.getSize() > 512 * 1024) {
            throw new IllegalArgumentException("Upload a JPEG or PNG up to 512 KiB");
        }
        try (var input = ImageIO.createImageInputStream(picture.getInputStream())) {
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                throw new IllegalArgumentException("Invalid profile image");
            }
            var reader = readers.next();
            try {
                reader.setInput(input);
                String format = reader.getFormatName().toLowerCase(java.util.Locale.ROOT);
                if (!("png".equals(format) || "jpeg".equals(format))
                        || reader.getWidth(0) > 2048 || reader.getHeight(0) > 2048) {
                    throw new IllegalArgumentException("Use a JPEG or PNG up to 2048 × 2048 pixels");
                }
                var image = reader.read(0);
                var output = new ByteArrayOutputStream();
                ImageIO.write(image, format, output);
                if (output.size() > 512 * 1024) {
                    throw new IllegalArgumentException("Choose a smaller image");
                }
                User user = loadPatient(principal);
                user.setProfilePicture("data:image/" + format + ";base64,"
                        + Base64.getEncoder().encodeToString(output.toByteArray()));
                return PatientProfileResponse.from(patients.save(user));
            } finally {
                reader.dispose();
            }
        } catch (IOException ex) {
            throw new IllegalArgumentException("Invalid profile image");
        }
    }

    @Transactional(readOnly = true)
    public QrCodeResponse generateQrCode(AccountPrincipal principal) {
        User user = loadPatient(principal);
        try {
            var matrix = new QRCodeWriter().encode(
                    "MEDIWAY-PATIENT:" + user.getId(), BarcodeFormat.QR_CODE, 300, 300);
            var output = new ByteArrayOutputStream();
            MatrixToImageWriter.writeToStream(matrix, "PNG", output);
            String image = "data:image/png;base64," + Base64.getEncoder().encodeToString(output.toByteArray());
            return new QrCodeResponse(image, "PAT-" + user.getId(), user.getName());
        } catch (Exception e) {
            throw new IllegalStateException("Failed to generate patient QR code", e);
        }
    }

    private User loadPatient(AccountPrincipal principal) {
        if (principal.profileId() == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return patients.findById(principal.profileId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }
}
