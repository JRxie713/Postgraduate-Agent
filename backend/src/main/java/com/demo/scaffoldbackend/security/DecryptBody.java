package com.demo.scaffoldbackend.security;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 标记接口请求体为密文，接收时先解密再交给 Bean Validation 校验。
 *
 * <p>用法：在 Controller 方法或其 {@code @RequestBody} 参数上标注本注解，
 * 前端把 JSON 明文用 {@code ENC(...)} 包裹后提交即可。</p>
 */
@Documented
@Target({ElementType.METHOD, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
public @interface DecryptBody {
}
