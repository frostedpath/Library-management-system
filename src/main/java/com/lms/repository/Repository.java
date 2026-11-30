package com.lms.repository;

import java.util.List;
import java.util.Optional;

/**
 * Generic persistence contract allowing in-memory, file, or database-backed storage implementations.
 *
 * @param <T>  entity type
 * @param <ID> identifier type
 */
public interface Repository<T, ID> {

    T save(T entity);

    Optional<T> findById(ID id);

    List<T> findAll();

    boolean existsById(ID id);

    boolean deleteById(ID id);

    long count();

    void clear();
}

