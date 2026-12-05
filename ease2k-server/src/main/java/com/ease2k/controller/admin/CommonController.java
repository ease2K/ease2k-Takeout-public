package com.ease2k.controller.admin;

import com.ease2k.authorization.AdminPermission;
import com.ease2k.authorization.RequiresAdminPermission;
import com.ease2k.result.Result;
import com.ease2k.service.ImageStorageService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 通用接口
 */
@RestController
@RequestMapping("/admin/common")
@RequiresAdminPermission(AdminPermission.CATALOG)
@RequiredArgsConstructor
@Tag(name = "通用接口", description = "图片上传")
public class CommonController {

    private final ImageStorageService imageStorageService;

    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "图片上传", description = "保存图片并返回访问地址")
    public Result<String> upload(@RequestParam(name = "file", required = false) MultipartFile file) {
        return Result.success(imageStorageService.save(file));
    }
}
