package id.kopds.kopkokobow.shared.infrastructure;

import id.kopds.kopkokobow.shared.domain.ProfilePhoto;
import id.kopds.kopkokobow.shared.domain.ProfilePhoto.OwnerType;
import id.kopds.kopkokobow.shared.domain.ProfilePhotoRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public class JdbcProfilePhotoRepository implements ProfilePhotoRepository {

    private final JdbcClient jdbc;

    public JdbcProfilePhotoRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<ProfilePhoto> findByOwner(OwnerType ownerType, Long ownerId) {
        return jdbc.sql("""
                SELECT owner_type, owner_id, content_type, content, updated_at, updated_by
                FROM profile_photos
                WHERE owner_type = :ownerType AND owner_id = :ownerId
                """)
                .param("ownerType", ownerType.name())
                .param("ownerId", ownerId)
                .query((rs, rowNum) -> new ProfilePhoto(
                        OwnerType.valueOf(rs.getString("owner_type")),
                        rs.getLong("owner_id"),
                        rs.getString("content_type"),
                        rs.getBytes("content"),
                        rs.getString("updated_at"),
                        rs.getString("updated_by")
                ))
                .optional();
    }

    @Override
    public void upsert(OwnerType ownerType, Long ownerId, String contentType, byte[] content, String updatedAt, String updatedBy) {
        int updated = jdbc.sql("""
                UPDATE profile_photos
                SET content_type = :contentType,
                    content = :content,
                    updated_at = :updatedAt,
                    updated_by = :updatedBy
                WHERE owner_type = :ownerType AND owner_id = :ownerId
                """)
                .param("contentType", contentType)
                .param("content", content)
                .param("updatedAt", updatedAt)
                .param("updatedBy", updatedBy)
                .param("ownerType", ownerType.name())
                .param("ownerId", ownerId)
                .update();

        if (updated == 0) {
            jdbc.sql("""
                    INSERT INTO profile_photos (owner_type, owner_id, content_type, content, updated_at, updated_by)
                    VALUES (:ownerType, :ownerId, :contentType, :content, :updatedAt, :updatedBy)
                    """)
                    .param("ownerType", ownerType.name())
                    .param("ownerId", ownerId)
                    .param("contentType", contentType)
                    .param("content", content)
                    .param("updatedAt", updatedAt)
                    .param("updatedBy", updatedBy)
                    .update();
        }
    }

    @Override
    public boolean deleteByOwner(OwnerType ownerType, Long ownerId) {
        int deleted = jdbc.sql("""
                DELETE FROM profile_photos
                WHERE owner_type = :ownerType AND owner_id = :ownerId
                """)
                .param("ownerType", ownerType.name())
                .param("ownerId", ownerId)
                .update();
        return deleted > 0;
    }
}
