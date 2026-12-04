package com.swyp.invite.image.controller;

import com.swyp.invite.image.dto.ImageUploadRequest;
import com.swyp.invite.image.dto.ImageUploadResponse;
import com.swyp.invite.image.service.ImageUploadService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/images")
@RequiredArgsConstructor
public class ImageUploadController {

    private final ImageUploadService imageUploadService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ImageUploadResponse issueUploadUrl(@Valid @RequestBody ImageUploadRequest request) {
        return imageUploadService.issueUploadUrl(request);
    }
}
