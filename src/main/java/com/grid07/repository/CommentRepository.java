package com.grid07.repository;

import com.grid07.entity.Comment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface CommentRepository extends JpaRepository<Comment, Long> {
    long countByPostIdAndAuthorType(Long postId, com.grid07.entity.Post.AuthorType authorType);
}
