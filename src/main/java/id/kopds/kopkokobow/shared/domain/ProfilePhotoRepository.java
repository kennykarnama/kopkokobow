package id.kopds.kopkokobow.shared.domain;

import id.kopds.kopkokobow.shared.domain.ProfilePhoto.OwnerType;

import java.util.Optional;

public interface ProfilePhotoRepository {
    Optional<ProfilePhoto> findByOwner(OwnerType ownerType, Long ownerId);
    void upsert(OwnerType ownerType, Long ownerId, String contentType, byte[] content, String updatedAt, String updatedBy);
    boolean deleteByOwner(OwnerType ownerType, Long ownerId);
}
