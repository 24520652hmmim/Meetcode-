package com.meetcode.user.repository;

import com.meetcode.user.domain.*;
import java.util.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

public interface UserRepository extends JpaRepository<User, UUID> {
    @EntityGraph(attributePaths = "roles")
    @Query("select u from User u where u.username = :identifier or u.email = :identifier")
    Optional<User> findForLogin(@Param("identifier") String identifier);
    @EntityGraph(attributePaths = "roles")
    @Query("select u from User u where u.id = :id")
    Optional<User> findWithRoles(@Param("id") UUID id);
    boolean existsByUsernameOrEmail(String username, String email);
    Optional<User> findByIdAndStatus(UUID id, UserStatus status);
}
