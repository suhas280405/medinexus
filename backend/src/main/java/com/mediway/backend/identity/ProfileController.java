package com.mediway.backend.identity;

import com.mediway.backend.identity.IdentityDtos.PatientProfileResponse;
import com.mediway.backend.identity.IdentityDtos.QrCodeResponse;
import com.mediway.backend.identity.IdentityDtos.UpdateProfileRequest;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping({"/profile", "/api/v1/profile"})
public class ProfileController {
    private final PatientProfileService profiles;

    public ProfileController(PatientProfileService profiles) {
        this.profiles = profiles;
    }

    @GetMapping
    public PatientProfileResponse me(Authentication auth) {
        return profiles.getProfile((AccountPrincipal) auth.getPrincipal());
    }

    @PutMapping
    public PatientProfileResponse update(@Valid @RequestBody UpdateProfileRequest input, Authentication auth) {
        return profiles.updateProfile((AccountPrincipal) auth.getPrincipal(), input);
    }

    @PutMapping(value = "/picture", consumes = "multipart/form-data")
    public PatientProfileResponse updatePicture(@RequestParam("picture") MultipartFile picture, Authentication auth) {
        return profiles.updatePicture((AccountPrincipal) auth.getPrincipal(), picture);
    }

    @GetMapping("/qrcode")
    public QrCodeResponse qr(Authentication auth) {
        return profiles.generateQrCode((AccountPrincipal) auth.getPrincipal());
    }
}
