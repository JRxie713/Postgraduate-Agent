package com.demo.scaffoldbackend.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 用户新增/更新请求体
 *
 * <p>该 DTO 同时用于注册、新增与部分字段更新，因此必填项由业务层按场景判断，
 * 这里只做长度与格式校验，避免局部更新（如只改角色）被必填校验拦截。</p>
 */
@Data
public class UserDTO {

    /** 登录账号 */
    @Size(min = 3, max = 50, message = "账号长度需在 3~50 个字符之间")
    private String userName;

    /** 加密密码 */
    @Size(min = 6, max = 64, message = "密码长度需在 6~64 个字符之间")
    private String pwd;

    /** 用户姓名 */
    @Size(max = 50, message = "姓名不能超过 50 个字符")
    private String realName;

    /** 联系电话 */
    @Pattern(regexp = "^$|^1[3-9]\\d{9}$", message = "手机号格式不正确")
    private String phone;

    /** 电子邮箱 */
    @Email(message = "邮箱格式不正确")
    @Size(max = 100, message = "邮箱不能超过 100 个字符")
    private String email;

    /** 角色：STUDENT/TEACHER/ADMIN */
    @Pattern(regexp = "^$|^(STUDENT|TEACHER|ADMIN)$", message = "角色只能是 STUDENT / TEACHER / ADMIN")
    private String userRole;

    /** 学生学号 */
    @Size(max = 50, message = "学号不能超过 50 个字符")
    private String studentNo;

    /** 意向报考专业 */
    @Size(max = 100, message = "报考专业不能超过 100 个字符")
    private String targetMajor;

    /** 督导模式 */
    @Size(max = 50, message = "督导模式不能超过 50 个字符")
    private String superviseMode;

    /** 账号状态 */
    @Size(max = 20, message = "账号状态不能超过 20 个字符")
    private String userStatus;

    /** 验证码标识（注册时校验） */
    @Size(max = 64, message = "验证码标识过长")
    private String captchaId;

    /** 图形验证码（注册时校验） */
    @Size(max = 10, message = "验证码长度不正确")
    private String captchaCode;
}
