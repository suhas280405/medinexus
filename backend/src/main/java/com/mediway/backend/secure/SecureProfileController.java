package com.mediway.backend.secure;

import com.mediway.backend.account.*;
import com.mediway.backend.entity.User;
import com.mediway.backend.repository.UserRepository;
import java.util.*;
import java.time.LocalDate;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;

@RestController
@RequestMapping("/profile")
public class SecureProfileController {
    private final UserRepository patients;private final AccountRepository accounts;
    public SecureProfileController(UserRepository patients,AccountRepository accounts) {this.patients=patients;this.accounts=accounts;}
    @GetMapping public User me(Authentication auth) {return patients.findById(((AccountPrincipal)auth.getPrincipal()).profileId()).orElseThrow();}
    @PutMapping @Transactional public User update(@RequestBody Map<String,String> input,Authentication auth) {
        User user=me(auth);
        // Explicit allowlist excludes identity, roles, credentials and immutable IDs.
        if (input.containsKey("name")) {String name=input.get("name");if(name==null || name.isBlank() || name.length()>100)throw new IllegalArgumentException("Invalid name");user.setName(name);var account=accounts.findById(((AccountPrincipal)auth.getPrincipal()).accountId()).orElseThrow();account.rename(name);accounts.save(account);}
        if(input.containsKey("phone"))user.setPhone(input.get("phone"));
        if(input.containsKey("address"))user.setAddress(input.get("address"));
        if(input.containsKey("gender"))user.setGender(input.get("gender"));
        if(input.containsKey("bloodType"))user.setBloodType(input.get("bloodType"));
        if(input.containsKey("allergies"))user.setAllergies(input.get("allergies"));
        if(input.containsKey("medications"))user.setMedications(input.get("medications"));
        if(input.containsKey("emergencyContact"))user.setEmergencyContact(input.get("emergencyContact"));
        if(input.containsKey("emergencyPhone"))user.setEmergencyPhone(input.get("emergencyPhone"));
        if(input.containsKey("profilePicture"))user.setProfilePicture(input.get("profilePicture"));
        if(input.containsKey("dateOfBirth") && input.get("dateOfBirth")!=null && !input.get("dateOfBirth").isBlank()) user.setDateOfBirth(LocalDate.parse(input.get("dateOfBirth")));
        return patients.save(user);
    }
    @GetMapping("/qrcode") public Map<String,Object> qr(Authentication auth) throws Exception {
        User user=me(auth);var matrix=new com.google.zxing.qrcode.QRCodeWriter().encode("MEDIWAY-PATIENT:"+user.getId(),com.google.zxing.BarcodeFormat.QR_CODE,300,300);
        var output=new java.io.ByteArrayOutputStream();com.google.zxing.client.j2se.MatrixToImageWriter.writeToStream(matrix,"PNG",output);
        return Map.of("qrCodeImage","data:image/png;base64,"+Base64.getEncoder().encodeToString(output.toByteArray()),"patientId","PAT-"+user.getId(),"patientName",user.getName());
    }
}
