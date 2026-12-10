package com.example.translator.repository;

import com.example.translator.entity.ChatRoom;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.EntityGraph;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ChatRoomRepository extends JpaRepository<ChatRoom, UUID> {
    @EntityGraph(attributePaths = "members")
    List<ChatRoom> findDistinctByMembers_IdOrderByCreatedAtDesc(UUID memberId);
    @EntityGraph(attributePaths = "members")
    List<ChatRoom> findAllByOrderByCreatedAtDesc();
    @EntityGraph(attributePaths = "members")
    Optional<ChatRoom> findByIdAndMembers_Id(UUID roomId, UUID memberId);
}
