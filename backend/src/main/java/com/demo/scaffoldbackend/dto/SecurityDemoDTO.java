package com.demo.scaffoldbackend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 密文请求体演示 DTO：解密后再做参数校验。
 */
@Data
public class SecurityDemoDTO {

    /** 消息内容，解密后不能为空且不超过 200 字 */
    @NotBlank(message = "message 不能为空")
    @Size(max = 200, message = "message 不能超过 200 字")
    private String message;
}
