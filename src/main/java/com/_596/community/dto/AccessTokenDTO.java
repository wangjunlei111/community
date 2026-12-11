package com._596.community.dto;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class AccessTokenDTO {
    public String client_id;
    public String client_secret;
    public String code;
    public String redirect_uri;
    public String state;
}
