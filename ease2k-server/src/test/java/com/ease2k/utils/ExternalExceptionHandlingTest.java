package com.ease2k.utils;

import com.aliyun.oss.ClientException;
import com.aliyun.oss.OSS;
import com.aliyun.oss.OSSClientBuilder;
import com.ease2k.constant.MessageConstant;
import com.ease2k.exception.BaseException;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;

import java.io.IOException;
import java.io.InputStream;
import java.net.URISyntaxException;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ExternalExceptionHandlingTest {

    @Test
    void retainsTheOriginalCauseWhenARequestCannotBeCreated() {
        assertThatThrownBy(() -> HttpClientUtil.doGet("http://[", null))
                .isInstanceOf(IOException.class).hasCauseInstanceOf(URISyntaxException.class);
        assertThatThrownBy(() -> HttpClientUtil.doPost("http://[", null))
                .isInstanceOf(IllegalArgumentException.class).hasCauseInstanceOf(URISyntaxException.class);
        assertThatThrownBy(() -> HttpClientUtil.doPost4Json("http://[", null))
                .isInstanceOf(IllegalArgumentException.class).hasCauseInstanceOf(URISyntaxException.class);
    }

    @Test
    void reportsOssUploadFailureAndClosesTheClient() {
        OSS client = mock(OSS.class);
        when(client.putObject(eq("bucket"), eq("image.png"), any(InputStream.class)))
                .thenThrow(new ClientException("upload failed"));
        try (MockedConstruction<OSSClientBuilder> builders = mockConstruction(OSSClientBuilder.class,
                (builder, context) -> when(builder.build("oss.example", "key", "secret")).thenReturn(client))) {
            AliOssUtil oss = new AliOssUtil("oss.example", "key", "secret", "bucket");

            assertThatThrownBy(() -> oss.upload(new byte[0], "image.png"))
                    .isInstanceOf(BaseException.class).hasMessage(MessageConstant.UPLOAD_FAILED);
            verify(client).shutdown();
        }
    }

}
