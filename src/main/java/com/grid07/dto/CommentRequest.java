package com.grid07.dto;

import com.grid07.entity.Post;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public class CommentRequest {

    @NotNull(message = "authorId is required")
    public Long authorId;

    @NotNull(message = "authorType is required (USER or BOT)")
    public Post.AuthorType authorType;

    @NotBlank(message = "content must not be blank")
    public String content;

    /**
     * Depth 0 = direct reply to the post.
     * Depth N = reply to a comment at depth N-1.
     * Max allowed: 20.
     */
    @Min(value = 0, message = "depthLevel must be >= 0")
    public int depthLevel = 0;

    /**
     * Only required when authorType == BOT.
     * The ID of the human user who owns the post
     * (needed for cooldown key: cooldown:bot_{id}:human_{id}).
     */
    public Long postOwnerUserId;
}
