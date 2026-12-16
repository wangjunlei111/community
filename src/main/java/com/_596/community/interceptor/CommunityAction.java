package com._596.community.interceptor;

import java.lang.annotation.*;

/** 只用于已登录用户通过表单提交的写操作。 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface CommunityAction {}
