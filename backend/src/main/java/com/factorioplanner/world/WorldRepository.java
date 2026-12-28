package com.factorioplanner.world;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

interface WorldRepository extends JpaRepository<WorldEntry, UUID> {

    /** Without the content, which takes up to a few megabytes. */
    record Title(UUID id, String name, Instant createdAt) {
    }

    @Query("select new com.factorioplanner.world.WorldRepository$Title(w.id, w.name, w.createdAt) from WorldEntry w order by w.createdAt desc")
    List<Title> titles();

    @Modifying
    @Query("delete from WorldEntry w where w.id = :id")
    void remove(UUID id);
}
