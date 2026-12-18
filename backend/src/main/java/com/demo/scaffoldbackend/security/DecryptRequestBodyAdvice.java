package com.demo.scaffoldbackend.security;

import com.demo.scaffoldbackend.common.exception.BusinessException;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.RequestBodyAdviceAdapter;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;

/**
 * 请求体解密切面：标注 {@link DecryptBody} 的接口，先把 {@code ENC(...)} 密文解成 JSON，
 * 再交给后续的消息转换器绑定与 {@code @Valid} 校验，业务代码无感知。
 */
@ControllerAdvice
public class DecryptRequestBodyAdvice extends RequestBodyAdviceAdapter {

    private final AesGcmCipher cipher;

    public DecryptRequestBodyAdvice(AesGcmCipher cipher) {
        this.cipher = cipher;
    }

    @Override
    public boolean supports(MethodParameter methodParameter, Type targetType,
                            Class<? extends HttpMessageConverter<?>> converterType) {
        return methodParameter.hasMethodAnnotation(DecryptBody.class)
                || methodParameter.hasParameterAnnotation(DecryptBody.class);
    }

    @Override
    public HttpInputMessage beforeBodyRead(HttpInputMessage inputMessage, MethodParameter parameter,
                                           Type targetType,
                                           Class<? extends HttpMessageConverter<?>> converterType)
            throws IOException {
        byte[] raw = inputMessage.getBody().readAllBytes();
        String text = new String(raw, StandardCharsets.UTF_8).trim();
        if (text.isEmpty()) {
            return inputMessage;
        }
        if (!AesGcmCipher.isEncrypted(text)) {
            throw new BusinessException(400, "请求体必须是 ENC(...) 密文");
        }
        if (!cipher.isReady()) {
            throw new BusinessException(503, "服务端未配置解密密钥，无法处理密文请求");
        }
        String json = cipher.decrypt(text);
        byte[] decrypted = json.getBytes(StandardCharsets.UTF_8);
        // 解密后统一按 JSON 交给消息转换器，避免前端以 text/plain 提交导致绑定失败
        HttpHeaders headers = new HttpHeaders();
        headers.putAll(inputMessage.getHeaders());
        headers.set(HttpHeaders.CONTENT_TYPE, "application/json");
        return new HttpInputMessage() {
            @Override
            public InputStream getBody() {
                return new ByteArrayInputStream(decrypted);
            }

            @Override
            public HttpHeaders getHeaders() {
                return headers;
            }
        };
    }
}
