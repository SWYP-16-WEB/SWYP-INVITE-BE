package com.swyp.invite.image.controller;

import com.swyp.invite.global.docs.ApiErrors;
import com.swyp.invite.global.error.ErrorCode;
import com.swyp.invite.image.dto.ImageUploadRequest;
import com.swyp.invite.image.dto.ImageUploadResponse;
import com.swyp.invite.image.service.ImageUploadService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "사진 올리기")
@RestController
@RequestMapping("/api/v1/images")
@RequiredArgsConstructor
public class ImageUploadController {

    private final ImageUploadService imageUploadService;

    @Operation(
            summary = "사진을 올릴 주소 받기",
            description =
                    "파일은 보내지 않음. 받은 uploadUrl로 화면이 S3에 직접 PUT 하고(5분 안에), photoKey를 이벤트 만들기에 보냄. 같은 IP에서 10분에 20번까지")
    @ApiErrors({
        ErrorCode.VALIDATION_FAILED,
        ErrorCode.FILE_TOO_LARGE,
        ErrorCode.UNSUPPORTED_FILE_TYPE,
        ErrorCode.TOO_MANY_ATTEMPTS
    })
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ImageUploadResponse issueUploadUrl(@Valid @RequestBody ImageUploadRequest request) {
        return imageUploadService.issueUploadUrl(request);
    }
}
