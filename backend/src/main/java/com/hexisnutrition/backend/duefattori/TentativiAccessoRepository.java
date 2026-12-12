package com.hexisnutrition.backend.duefattori;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface TentativiAccessoRepository extends JpaRepository<TentativiAccesso, String> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from TentativiAccesso t where t.email = :email")
    Optional<TentativiAccesso> perAggiornamento(@Param("email") String email);
}
