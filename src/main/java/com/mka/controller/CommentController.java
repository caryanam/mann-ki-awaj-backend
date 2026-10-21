package com.mka.controller;

import com.mka.dto.request.CreateCommentRequest;
import com.mka.dto.response.ApiResponse;
import com.mka.dto.response.CommentResponse;
import com.mka.service.CommentService;
import com.mka.util.PrincipalUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
@Tag(name = "Comments", description = "Comment & Reply APIs")
@RequiredArgsConstructor
public class CommentController {

    private final CommentService commentService;

    @PostMapping("/posts/{postId}/comments")
    @Operation(summary = "Add comment to a post with AI moderation")
    public ResponseEntity<ApiResponse<CommentResponse>> createComment(
            @AuthenticationPrincipal Object principalObj,
            @PathVariable Long postId,
            @Valid @RequestBody CreateCommentRequest request) {

        String email = PrincipalUtils.resolveUsername(principalObj);
        if (email == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(
                    ApiResponse.<CommentResponse>builder()
                            .success(false)
                            .message("Authentication required")
                            .build()
            );
        }

        CommentResponse comment = commentService.createComment(email, postId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(
                ApiResponse.<CommentResponse>builder()
                        .success(true)
                        .message("Comment added successfully")
                        .data(comment)
                        .build()
        );
    }

    @GetMapping("/comments/me")
    @Operation(summary = "Get comments and replies authored by current authenticated user with pagination")
    public ResponseEntity<ApiResponse<Page<CommentResponse>>> getMyComments(
            @AuthenticationPrincipal Object principalObj,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {

        String email = PrincipalUtils.resolveUsername(principalObj);
        if (email == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(
                    ApiResponse.<Page<CommentResponse>>builder()
                            .success(false)
                            .message("Authentication required")
                            .build()
            );
        }

        Page<CommentResponse> comments = commentService.getMyComments(
                email, com.mka.util.PageLimits.of(page, size, Sort.by("createdAt").descending()));

        return ResponseEntity.ok(
                ApiResponse.<Page<CommentResponse>>builder()
                        .success(true)
                        .message("User comments retrieved successfully")
                        .data(comments)
                        .build()
        );
    }

    @PostMapping("/topics/{topicId}/comments")
    @Operation(summary = "Add an opinion directly to a user-created subtopic")
    public ResponseEntity<ApiResponse<CommentResponse>> createTopicComment(
            @AuthenticationPrincipal Object principalObj,
            @PathVariable Long topicId,
            @Valid @RequestBody CreateCommentRequest request) {

        String email = PrincipalUtils.resolveUsername(principalObj);
        if (email == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(
                    ApiResponse.<CommentResponse>builder()
                            .success(false)
                            .message("Authentication required")
                            .build()
            );
        }

        CommentResponse comment = commentService.createTopicComment(email, topicId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(
                ApiResponse.<CommentResponse>builder().success(true)
                        .message("Opinion added successfully").data(comment).build());
    }

    @GetMapping("/topics/{topicId}/comments")
    @Operation(summary = "Get opinions for a user-created subtopic")
    public ResponseEntity<ApiResponse<Page<CommentResponse>>> getTopicComments(
            @AuthenticationPrincipal Object principalObj,
            @PathVariable Long topicId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        String email = PrincipalUtils.resolveUsername(principalObj);
        Page<CommentResponse> comments = commentService.getCommentsByTopicId(
                email, topicId, com.mka.util.PageLimits.of(page, size, Sort.by("createdAt").ascending()));
        return ResponseEntity.ok(ApiResponse.<Page<CommentResponse>>builder().success(true)
                .message("Opinions retrieved successfully").data(comments).build());
    }

    @PostMapping({"/pulse/{pulseItemId}/comments", "/pulse-items/{pulseItemId}/comments", "/v1/pulse/{pulseItemId}/comments", "/v1/pulse-items/{pulseItemId}/comments"})
    @Operation(summary = "Add comment directly to a Pulse item")
    public ResponseEntity<ApiResponse<CommentResponse>> createPulseComment(
            @AuthenticationPrincipal Object principalObj,
            @PathVariable Long pulseItemId,
            @Valid @RequestBody CreateCommentRequest request) {

        String email = PrincipalUtils.resolveUsername(principalObj);
        if (email == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(
                    ApiResponse.<CommentResponse>builder()
                            .success(false)
                            .message("Authentication required")
                            .build()
            );
        }

        CommentResponse comment = commentService.createPulseComment(email, pulseItemId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(
                ApiResponse.<CommentResponse>builder()
                        .success(true)
                        .message("Comment added successfully")
                        .data(comment)
                        .build()
        );
    }

    @GetMapping({"/pulse/{pulseItemId}/comments", "/pulse-items/{pulseItemId}/comments", "/v1/pulse/{pulseItemId}/comments", "/v1/pulse-items/{pulseItemId}/comments"})
    @Operation(summary = "Get comments for a Pulse item with translation and nested replies")
    public ResponseEntity<ApiResponse<Page<CommentResponse>>> getPulseComments(
            @AuthenticationPrincipal Object principalObj,
            @PathVariable Long pulseItemId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {

        String email = PrincipalUtils.resolveUsername(principalObj);
        Page<CommentResponse> comments = commentService.getCommentsByPulseItemId(
                email, pulseItemId, com.mka.util.PageLimits.of(page, size, Sort.by("createdAt").ascending()));

        return ResponseEntity.ok(
                ApiResponse.<Page<CommentResponse>>builder()
                        .success(true)
                        .message("Comments retrieved successfully")
                        .data(comments)
                        .build()
        );
    }

    @PostMapping({"/comments/{commentId}/reply", "/comments/{commentId}/replies"})
    @Operation(summary = "Reply to an existing comment")
    public ResponseEntity<ApiResponse<CommentResponse>> replyToComment(
            @AuthenticationPrincipal Object principalObj,
            @PathVariable Long commentId,
            @Valid @RequestBody CreateCommentRequest request) {

        String email = PrincipalUtils.resolveUsername(principalObj);
        if (email == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(
                    ApiResponse.<CommentResponse>builder()
                            .success(false)
                            .message("Authentication required")
                            .build()
            );
        }

        CommentResponse reply = commentService.replyToComment(email, commentId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(
                ApiResponse.<CommentResponse>builder()
                        .success(true)
                        .message("Reply added successfully")
                        .data(reply)
                        .build()
        );
    }

    @GetMapping("/posts/{postId}/comments")
    @Operation(summary = "Get comments for a post with translation and nested replies")
    public ResponseEntity<ApiResponse<Page<CommentResponse>>> getCommentsByPostId(
            @AuthenticationPrincipal Object principalObj,
            @PathVariable String postId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {

        if (postId != null && postId.toUpperCase().startsWith("PULSE_")) {
            try {
                Long pulseId = Long.parseLong(postId.substring(6));
                String email = PrincipalUtils.resolveUsername(principalObj);
                Page<CommentResponse> comments = commentService.getCommentsByPulseItemId(
                        email, pulseId, com.mka.util.PageLimits.of(page, size, Sort.by("createdAt").ascending()));
                return ResponseEntity.ok(
                        ApiResponse.<Page<CommentResponse>>builder()
                                .success(true)
                                .message("Comments retrieved successfully")
                                .data(comments)
                                .build()
                );
            } catch (NumberFormatException ignored) {}
        }

        Long numericPostId;
        try {
            numericPostId = Long.parseLong(postId);
        } catch (NumberFormatException e) {
            return ResponseEntity.ok(
                    ApiResponse.<Page<CommentResponse>>builder()
                            .success(true)
                            .message("Comments retrieved successfully")
                            .data(Page.empty(PageRequest.of(page, size)))
                            .build()
            );
        }

        String email = PrincipalUtils.resolveUsername(principalObj);
        Page<CommentResponse> comments = commentService.getCommentsByPostId(
                email, numericPostId, com.mka.util.PageLimits.of(page, size, Sort.by("createdAt").ascending()));

        return ResponseEntity.ok(
                ApiResponse.<Page<CommentResponse>>builder()
                        .success(true)
                        .message("Comments retrieved successfully")
                        .data(comments)
                        .build()
        );
    }

    @PutMapping("/comments/{id}")
    @Operation(summary = "Update comment by ID")
    public ResponseEntity<ApiResponse<CommentResponse>> updateComment(
            @AuthenticationPrincipal Object principalObj,
            @PathVariable Long id,
            @Valid @RequestBody CreateCommentRequest request) {

        String email = PrincipalUtils.resolveUsername(principalObj);
        if (email == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(
                    ApiResponse.<CommentResponse>builder()
                            .success(false)
                            .message("Authentication required")
                            .build()
            );
        }

        CommentResponse updated = commentService.updateComment(email, id, request);
        return ResponseEntity.ok(
                ApiResponse.<CommentResponse>builder()
                        .success(true)
                        .message("Comment updated successfully")
                        .data(updated)
                        .build()
        );
    }

    @DeleteMapping("/comments/{id}")
    @Operation(summary = "Delete comment by ID")
    public ResponseEntity<ApiResponse<Void>> deleteComment(
            @AuthenticationPrincipal Object principalObj,
            @PathVariable Long id) {

        String email = PrincipalUtils.resolveUsername(principalObj);
        if (email == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(
                    ApiResponse.<Void>builder()
                            .success(false)
                            .message("Authentication required")
                            .build()
            );
        }

        commentService.deleteComment(email, id);
        return ResponseEntity.ok(
                ApiResponse.<Void>builder()
                        .success(true)
                        .message("Comment deleted successfully")
                        .build()
        );
    }
}
