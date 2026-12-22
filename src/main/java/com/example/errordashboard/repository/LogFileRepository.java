package com.example.errordashboard.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.example.errordashboard.model.LogFile;

public interface LogFileRepository extends JpaRepository<LogFile, String> {

    Page<LogFile> findByOriginalFilenameContainingIgnoreCase(String filename, Pageable pageable);

    @Query("select coalesce(sum(l.sizeBytes), 0), coalesce(sum(l.errorCount), 0), count(l) from LogFile l")
    List<Object[]> summarize();

    @Query("select l from LogFile l where l.id = :id")
    Optional<LogFile> findMetadata(@Param("id") String id);
}
