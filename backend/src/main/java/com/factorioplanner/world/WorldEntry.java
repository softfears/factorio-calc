package com.factorioplanner.world;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.springframework.data.domain.Persistable;

import java.time.Instant;
import java.util.UUID;

/**
 * A world that was read. Only what the machines did is kept, not the save: the review is worked out anew each time,
 * so better rules apply to old worlds too.
 */
@Entity
@Table(name = "world")
class WorldEntry implements Persistable<UUID> {

    @Id
    UUID id;

    @Column(nullable = false)
    String name;

    /** Names of mods that could not be loaded, one in a line. */
    @Column(name = "missing_mods", nullable = false)
    String missingMods;

    /** {@link WorldCensus} as packed JSON. */
    @Column(nullable = false)
    byte[] census;

    @Column(name = "created_at", nullable = false, updatable = false)
    Instant createdAt;

    protected WorldEntry() {
    }

    WorldEntry(UUID id, String name, String missingMods, byte[] census, Instant createdAt) {
        this.id = id;
        this.name = name;
        this.missingMods = missingMods;
        this.census = census;
        this.createdAt = createdAt;
    }

    @Override
    public UUID getId() {
        return id;
    }

    /** Entries are written once and never changed. */
    @Override
    public boolean isNew() {
        return true;
    }
}
