package com.ease2k.utils;

import com.aliyun.oss.ClientException;
import com.aliyun.oss.OSS;
import com.aliyun.oss.OSSClientBuilder;
import com.aliyun.oss.OSSException;
import com.ease2k.constant.MessageConstant;
import com.ease2k.exception.BaseException;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import java.io.ByteArrayInputStream;

@Data
@AllArgsConstructor
@Slf4j
public class AliOssUtil {

    private String endpoint;
    private String accessKeyId;
    private String accessKeySecret;
    private String bucketName;

    /**
     * 文件上传
     *
     * @param bytes
     * @param objectName
     * @return
     */
    public String upload(byte[] bytes, String objectName) {

        try {
            OSS ossClient = new OSSClientBuilder().build(endpoint, accessKeyId, accessKeySecret);
            try {
                ossClient.putObject(bucketName, objectName, new ByteArrayInputStream(bytes));
            } finally {
                ossClient.shutdown();
            }
        } catch (OSSException | ClientException | IllegalArgumentException ex) {
            log.error("OSS 上传失败 ({})", ex.getClass().getSimpleName());
            throw new BaseException(MessageConstant.UPLOAD_FAILED);
        }

        //文件访问路径规则 https://BucketName.Endpoint/ObjectName
        StringBuilder stringBuilder = new StringBuilder("https://");
        stringBuilder
                .append(bucketName)
                .append(".")
                .append(endpoint)
                .append("/")
                .append(objectName);

        // 上传路径可能含用户文件名，调试日志只记录结果。
        log.debug("OSS 上传成功");

        return stringBuilder.toString();
    }
}
