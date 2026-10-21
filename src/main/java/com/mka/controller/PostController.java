package com.mka.controller;

import com.mka.dto.request.CreatePostRequest;
import com.mka.dto.request.UpdatePostRequest;
import com.mka.dto.response.ApiResponse;
import com.mka.dto.response.PostResponse;
import com.mka.service.PostService;
import com.mka.service.SavedPostService;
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
@RequestMapping("/api/posts")
@Tag(name = "Posts", description = "Post, Feed & Saved Posts APIs")
@RequiredArgsConstructor
public class PostController {

    private final PostService postService;
    private final SavedPostService savedPostService;

    @PostMapping
    @Operation(summary = "Create a new post with optional image, topic, type and AI moderation")
    public ResponseEntity<ApiResponse<PostResponse>> createPost(
            @AuthenticationPrincipal Object principalObj,
            @Valid @RequestBody CreatePostRequest request) {

        String email = PrincipalUtils.resolveUsername(principalObj);
        if (email == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(
                    ApiResponse.<PostResponse>builder()
                            .success(false)
                            .message("Authentication required")
                            .build()
            );
        }

        PostResponse post = postService.createPost(email, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(
                ApiResponse.<PostResponse>builder()
                        .success(true)
                        .message("Post created successfully")
                        .data(post)
                        .build()
        );
    }

    @PostMapping(value = "/voice-note", consumes = org.springframework.http.MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Publish a voice note post with audio file attachment")
    public ResponseEntity<ApiResponse<PostResponse>> publishVoiceNote(
            @AuthenticationPrincipal Object principalObj,
            @RequestParam(value = "file", required = false) org.springframework.web.multipart.MultipartFile file,
            @RequestParam(value = "title", required = false) String title,
            @RequestParam(value = "caption", required = false) String caption,
            @RequestParam(value = "topic", required = false) String topic,
            @RequestParam(value = "mood", required = false) String mood,
            @RequestParam(value = "imageUrl", required = false) String imageUrl,
            @RequestParam(value = "isMusicCommunity", required = false, defaultValue = "true") Boolean isMusicCommunity) {

        String email = PrincipalUtils.resolveUsername(principalObj);
        if (email == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(
                    ApiResponse.<PostResponse>builder()
                            .success(false)
                            .message("Authentication required")
                            .build()
            );
        }

        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Voice note requires a valid audio recording file.");
        }

        String audioUrl = null;
        try {
            java.io.File uploadsDir = new java.io.File("uploads");
            if (!uploadsDir.exists()) {
                uploadsDir.mkdirs();
            }
            String ext = ".wav";
            String orig = file.getOriginalFilename();
            if (orig != null && orig.contains(".")) {
                ext = orig.substring(orig.lastIndexOf("."));
            }
            String fileName = java.util.UUID.randomUUID().toString() + ext;
            java.io.File destFile = new java.io.File(uploadsDir, fileName).getAbsoluteFile();
            try (java.io.InputStream is = file.getInputStream()) {
                java.nio.file.Files.copy(is, destFile.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            audioUrl = "/uploads/" + fileName;
        } catch (Exception e) {
            throw new IllegalArgumentException("Could not save uploaded audio file: " + e.getMessage());
        }

        String postTitle = (title != null && !title.isBlank()) ? title.trim() : "Voice Note";
        String postContent = (caption != null && !caption.isBlank()) ? caption.trim() : postTitle;

        CreatePostRequest request = CreatePostRequest.builder()
                .title(postTitle)
                .content(postContent)
                .caption(caption)
                .topic(topic != null && !topic.isBlank() ? topic : "GENERAL")
                .mood(mood != null && !mood.isBlank() ? mood : "NEUTRAL")
                .type(com.mka.enums.PostType.VOICE_NOTE)
                .audioUrl(audioUrl)
                .imageUrl(imageUrl)
                .isMusicCommunity(isMusicCommunity != null ? isMusicCommunity : true)
                .build();

        PostResponse post = postService.createPost(email, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(
                ApiResponse.<PostResponse>builder()
                        .success(true)
                        .message("Voice note published successfully")
                        .data(post)
                        .build()
        );
    }

    @GetMapping
    @Operation(summary = "Get post feed with optional topic filter, community filter, and automatic AI translation")
    public ResponseEntity<ApiResponse<Page<PostResponse>>> getFeed(
            @AuthenticationPrincipal Object principalObj,
            @RequestParam(required = false) String topic,
            @RequestParam(required = false) String community,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "createdAt") String sortBy,
            @RequestParam(defaultValue = "desc") String direction) {

        Sort.Direction sortDirection = direction.equalsIgnoreCase("asc")
                ? Sort.Direction.ASC
                : Sort.Direction.DESC;
        Sort sort = Sort.by(sortDirection, sortBy);
        if (!"id".equalsIgnoreCase(sortBy)) {
            sort = sort.and(Sort.by(sortDirection, "id"));
        }
        String email = PrincipalUtils.resolveUsername(principalObj);
        Page<PostResponse> feed = postService.getFeed(email, topic, community, com.mka.util.PageLimits.of(page, size, sort));

        return ResponseEntity.ok(
                ApiResponse.<Page<PostResponse>>builder()
                        .success(true)
                        .message("Post feed retrieved successfully")
                        .data(feed)
                        .build()
        );
    }

    @GetMapping({"/pulse/{pulseItemId}", "/pulse-items/{pulseItemId}"})
    @Operation(summary = "Get user takes (posts) linked to a Pulse item")
    public ResponseEntity<ApiResponse<Page<PostResponse>>> getPostsByPulseItemId(
            @AuthenticationPrincipal Object principalObj,
            @PathVariable Long pulseItemId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        String email = PrincipalUtils.resolveUsername(principalObj);
        Page<PostResponse> takes = postService.getPostsByPulseItemId(
                email, pulseItemId, com.mka.util.PageLimits.of(page, size, Sort.by("createdAt").descending()));
        return ResponseEntity.ok(
                ApiResponse.<Page<PostResponse>>builder()
                        .success(true)
                        .message("Takes retrieved successfully")
                        .data(takes)
                        .build()
        );
    }

    @GetMapping("/saved")
    @Operation(summary = "Get list of saved/bookmarked posts for current user")
    public ResponseEntity<ApiResponse<Page<PostResponse>>> getSavedPosts(
            @AuthenticationPrincipal Object principalObj,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {

        String email = PrincipalUtils.resolveUsername(principalObj);
        if (email == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(
                    ApiResponse.<Page<PostResponse>>builder()
                            .success(false)
                            .message("Authentication required")
                            .build()
            );
        }

        Page<PostResponse> savedPosts = savedPostService.getSavedPosts(email, PageRequest.of(page, size));
        return ResponseEntity.ok(
                ApiResponse.<Page<PostResponse>>builder()
                        .success(true)
                        .message("Saved posts retrieved successfully")
                        .data(savedPosts)
                        .build()
        );
    }

    @GetMapping("/me")
    @Operation(summary = "Get posts authored by current authenticated user with pagination")
    public ResponseEntity<ApiResponse<Page<PostResponse>>> getMyPosts(
            @AuthenticationPrincipal Object principalObj,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt") String sortBy,
            @RequestParam(defaultValue = "desc") String direction) {

        String email = PrincipalUtils.resolveUsername(principalObj);
        if (email == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(
                    ApiResponse.<Page<PostResponse>>builder()
                            .success(false)
                            .message("Authentication required")
                            .build()
            );
        }

        Sort.Direction sortDirection = direction.equalsIgnoreCase("asc") ? Sort.Direction.ASC : Sort.Direction.DESC;
        Page<PostResponse> posts = postService.getMyPosts(
                email, PageRequest.of(page, size, Sort.by(sortDirection, sortBy)));

        return ResponseEntity.ok(
                ApiResponse.<Page<PostResponse>>builder()
                        .success(true)
                        .message("User posts retrieved successfully")
                        .data(posts)
                        .build()
        );
    }

    @GetMapping("/liked")
    @Operation(summary = "Get posts liked by current authenticated user with pagination")
    public ResponseEntity<ApiResponse<Page<PostResponse>>> getLikedPosts(
            @AuthenticationPrincipal Object principalObj,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {

        String email = PrincipalUtils.resolveUsername(principalObj);
        if (email == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(
                    ApiResponse.<Page<PostResponse>>builder()
                            .success(false)
                            .message("Authentication required")
                            .build()
            );
        }

        Page<PostResponse> likedPosts = postService.getLikedPosts(email, PageRequest.of(page, size));
        return ResponseEntity.ok(
                ApiResponse.<Page<PostResponse>>builder()
                        .success(true)
                        .message("Liked posts retrieved successfully")
                        .data(likedPosts)
                        .build()
        );
    }

    @PostMapping("/{id}/save")
    @Operation(summary = "Save/Bookmark a post")
    public ResponseEntity<ApiResponse<Void>> savePost(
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

        savedPostService.savePost(email, id);
        return ResponseEntity.ok(
                ApiResponse.<Void>builder()
                        .success(true)
                        .message("Post saved successfully")
                        .build()
        );
    }

    @DeleteMapping("/{id}/save")
    @Operation(summary = "Remove post from saved/bookmarked list")
    public ResponseEntity<ApiResponse<Void>> unsavePost(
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

        savedPostService.unsavePost(email, id);
        return ResponseEntity.ok(
                ApiResponse.<Void>builder()
                        .success(true)
                        .message("Post removed from saved list")
                        .build()
        );
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get post details by ID with AI translation")
    public ResponseEntity<ApiResponse<PostResponse>> getPostById(
            @AuthenticationPrincipal Object principalObj,
            @PathVariable Long id) {

        String email = PrincipalUtils.resolveUsername(principalObj);
        PostResponse post = postService.getPostById(email, id);
        return ResponseEntity.ok(
                ApiResponse.<PostResponse>builder()
                        .success(true)
                        .message("Post retrieved successfully")
                        .data(post)
                        .build()
        );
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update post content by ID")
    public ResponseEntity<ApiResponse<PostResponse>> updatePost(
            @AuthenticationPrincipal Object principalObj,
            @PathVariable Long id,
            @Valid @RequestBody UpdatePostRequest request) {

        String email = PrincipalUtils.resolveUsername(principalObj);
        if (email == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(
                    ApiResponse.<PostResponse>builder()
                            .success(false)
                            .message("Authentication required")
                            .build()
            );
        }

        PostResponse updated = postService.updatePost(email, id, request);
        return ResponseEntity.ok(
                ApiResponse.<PostResponse>builder()
                        .success(true)
                        .message("Post updated successfully")
                        .data(updated)
                        .build()
        );
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete post by ID")
    public ResponseEntity<ApiResponse<Void>> deletePost(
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

        postService.deletePost(email, id);
        return ResponseEntity.ok(
                ApiResponse.<Void>builder()
                        .success(true)
                        .message("Post deleted successfully")
                        .build()
        );
    }
}
