package id.kopds.kopkokobow.shared.infrastructure;

import id.kopds.kopkokobow.shared.application.ProfilePhotoService;
import id.kopds.kopkokobow.shared.domain.ProfilePhoto;
import id.kopds.kopkokobow.shared.domain.ProfilePhoto.OwnerType;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.concurrent.TimeUnit;

@RestController
@RequestMapping("/api/avatars")
public class ProfilePhotoController {

    private final ProfilePhotoService profilePhotoService;

    public ProfilePhotoController(ProfilePhotoService profilePhotoService) {
        this.profilePhotoService = profilePhotoService;
    }

    @GetMapping("/members/{id}")
    public ResponseEntity<byte[]> getMemberAvatar(@PathVariable Long id) {
        return toResponse(OwnerType.MEMBER, id);
    }

    @GetMapping("/users/{id}")
    public ResponseEntity<byte[]> getUserAvatar(@PathVariable Long id) {
        return toResponse(OwnerType.USER, id);
    }

    private ResponseEntity<byte[]> toResponse(OwnerType ownerType, Long ownerId) {
        return profilePhotoService.loadPhoto(ownerType, ownerId)
                .map(this::buildImageResponse)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    private ResponseEntity<byte[]> buildImageResponse(ProfilePhoto photo) {
        MediaType mediaType = MediaType.parseMediaType(photo.contentType());
        return ResponseEntity.ok()
                .contentType(mediaType)
                .cacheControl(CacheControl.maxAge(1, TimeUnit.DAYS).cachePrivate())
                .body(photo.content());
    }
}
