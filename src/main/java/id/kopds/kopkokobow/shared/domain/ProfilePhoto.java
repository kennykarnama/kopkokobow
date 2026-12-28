package id.kopds.kopkokobow.shared.domain;

public record ProfilePhoto(
        OwnerType ownerType,
        Long ownerId,
        String contentType,
        byte[] content,
        String updatedAt,
        String updatedBy
) {
    public enum OwnerType {
        MEMBER,
        USER
    }
}
