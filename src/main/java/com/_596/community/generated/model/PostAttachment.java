package com._596.community.generated.model;

import jakarta.annotation.Generated;

public class PostAttachment {
    @Generated(value="org.mybatis.generator.api.MyBatisGenerator", comments="Source field: PUBLIC.QUESTION.ID")
    private Long id;

    @Generated(value="org.mybatis.generator.api.MyBatisGenerator", comments="Source field: PUBLIC.QUESTION.IMAGE_TYPE")
    private String imageType;

    @Generated(value="org.mybatis.generator.api.MyBatisGenerator", comments="Source field: PUBLIC.QUESTION.IMAGE_CONTENT")
    private byte[] imageContent;

    @Generated(value="org.mybatis.generator.api.MyBatisGenerator", comments="Source field: PUBLIC.QUESTION.ID")
    public Long getId() {
        return id;
    }

    @Generated(value="org.mybatis.generator.api.MyBatisGenerator", comments="Source field: PUBLIC.QUESTION.ID")
    public void setId(Long id) {
        this.id = id;
    }

    @Generated(value="org.mybatis.generator.api.MyBatisGenerator", comments="Source field: PUBLIC.QUESTION.IMAGE_TYPE")
    public String getImageType() {
        return imageType;
    }

    @Generated(value="org.mybatis.generator.api.MyBatisGenerator", comments="Source field: PUBLIC.QUESTION.IMAGE_TYPE")
    public void setImageType(String imageType) {
        this.imageType = imageType;
    }

    @Generated(value="org.mybatis.generator.api.MyBatisGenerator", comments="Source field: PUBLIC.QUESTION.IMAGE_CONTENT")
    public byte[] getImageContent() {
        return imageContent;
    }

    @Generated(value="org.mybatis.generator.api.MyBatisGenerator", comments="Source field: PUBLIC.QUESTION.IMAGE_CONTENT")
    public void setImageContent(byte[] imageContent) {
        this.imageContent = imageContent;
    }
}