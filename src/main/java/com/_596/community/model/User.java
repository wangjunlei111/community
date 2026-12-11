package com._596.community.model;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class User {
    private Integer id;
    private String accountId;
    private String name;
    private String bio;
    private String avatarUrl;
    private String token;
    private Long gmtCreate;
    private Integer gmtModified;
}
