package com._596.community.dto;

import com.alibaba.fastjson.annotation.JSONField;
import lombok.Getter;
import lombok.Setter;

import java.io.Serializable;

@Getter
@Setter
public class GithubUser implements Serializable {
    private static final long serialVersionUID = 1L;

    private String name;
    private String login;
    private Long id;
    private String bio;

    @JSONField(name = "avatar_url")
    private String avatarUrl;

    public String getDisplayName() {
        return name == null || name.isBlank() ? login : name;
    }
}
