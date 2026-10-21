package com.mka.controller;

import com.mka.dto.request.ReactionRequest;
import com.mka.dto.response.ApiResponse;
import com.mka.service.ReactionService;
import com.mka.util.PrincipalUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
@Tag(name = "Reactions", description = "Rich Emoji Reaction APIs for Posts and Comments")
@RequiredArgsConstructor
public class ReactionController {

    private final ReactionService reactionService;

    @PostMapping("/posts/{id}/react")
    @Operation(summary = "Add or update a rich reaction on a post (LIKE, LOVE, HAHA, WOW, SAD, ANGRY)")
    public ResponseEntity<ApiResponse<Void>> reactToPost(
            @AuthenticationPrincipal Object principalObj,
            @PathVariable Long id,
            @Valid @RequestBody ReactionRequest request) {

        String email = PrincipalUtils.resolveUsername(principalObj);
        if (email == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(
                    ApiResponse.<Void>builder()
                            .success(false)
                            .message("Authentication required")
                            .build()
            );
        }

        reactionService.reactToPost(email, id, request);
        return ResponseEntity.ok(
                ApiResponse.<Void>builder()
                        .success(true)
                        .message("Reaction added/updated successfully")
                        .build()
        );
    }

    @DeleteMapping("/posts/{id}/react")
    @Operation(summary = "Remove reaction from a post")
    public ResponseEntity<ApiResponse<Void>> removePostReaction(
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

        reactionService.removePostReaction(email, id);
        return ResponseEntity.ok(
                ApiResponse.<Void>builder()
                        .success(true)
                        .message("Reaction removed successfully")
                        .build()
        );
    }

    @PostMapping("/comments/{id}/react")
    @Operation(summary = "Add or update a rich reaction on a comment")
    public ResponseEntity<ApiResponse<Void>> reactToComment(
            @AuthenticationPrincipal Object principalObj,
            @PathVariable Long id,
            @Valid @RequestBody ReactionRequest request) {

        String email = PrincipalUtils.resolveUsername(principalObj);
        if (email == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(
                    ApiResponse.<Void>builder()
                            .success(false)
                            .message("Authentication required")
                            .build()
            );
        }

        reactionService.reactToComment(email, id, request);
        return ResponseEntity.ok(
                ApiResponse.<Void>builder()
                        .success(true)
                        .message("Reaction added/updated successfully")
                        .build()
        );
    }

    @DeleteMapping("/comments/{id}/react")
    @Operation(summary = "Remove reaction from a comment")
    public ResponseEntity<ApiResponse<Void>> removeCommentReaction(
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

        reactionService.removeCommentReaction(email, id);
        return ResponseEntity.ok(
                ApiResponse.<Void>builder()
                        .success(true)
                        .message("Reaction removed successfully")
                        .build()
        );
    }
}
