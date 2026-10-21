package com.mka.controller;

import com.mka.dto.response.ApiResponse;
import com.mka.service.LikeService;
import com.mka.util.PrincipalUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
@Tag(name = "Likes", description = "Like & Unlike APIs for Posts and Comments")
@RequiredArgsConstructor
public class LikeController {

    private final LikeService likeService;

    @PostMapping("/posts/{id}/like")
    @Operation(summary = "Like a post")
    public ResponseEntity<ApiResponse<Void>> likePost(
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

        likeService.likePost(email, id);
        return ResponseEntity.ok(
                ApiResponse.<Void>builder()
                        .success(true)
                        .message("Post liked successfully")
                        .build()
        );
    }

    @DeleteMapping("/posts/{id}/like")
    @Operation(summary = "Unlike a post")
    public ResponseEntity<ApiResponse<Void>> unlikePost(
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

        likeService.unlikePost(email, id);
        return ResponseEntity.ok(
                ApiResponse.<Void>builder()
                        .success(true)
                        .message("Post unliked successfully")
                        .build()
        );
    }

    @PostMapping("/comments/{id}/like")
    @Operation(summary = "Like a comment")
    public ResponseEntity<ApiResponse<Void>> likeComment(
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

        likeService.likeComment(email, id);
        return ResponseEntity.ok(
                ApiResponse.<Void>builder()
                        .success(true)
                        .message("Comment liked successfully")
                        .build()
        );
    }

    @DeleteMapping("/comments/{id}/like")
    @Operation(summary = "Unlike a comment")
    public ResponseEntity<ApiResponse<Void>> unlikeComment(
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

        likeService.unlikeComment(email, id);
        return ResponseEntity.ok(
                ApiResponse.<Void>builder()
                        .success(true)
                        .message("Comment unliked successfully")
                        .build()
        );
    }
}
