package com.demo.scaffoldbackend.assistant.vo;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class EncouragementVO {

    private String mode;
    private String title;
    private String content;
}
