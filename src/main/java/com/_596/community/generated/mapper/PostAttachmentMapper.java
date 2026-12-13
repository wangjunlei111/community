package com._596.community.generated.mapper;

import com._596.community.generated.model.PostAttachment;
import jakarta.annotation.Generated;
import java.util.List;
import org.apache.ibatis.annotations.Result;
import org.apache.ibatis.annotations.Results;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.type.JdbcType;

public interface PostAttachmentMapper {
    @Generated(value="org.mybatis.generator.api.MyBatisGenerator", comments="Source Table: PUBLIC.QUESTION")
    @Select({
        "select",
        "ID, IMAGE_TYPE, IMAGE_CONTENT",
        "from PUBLIC.QUESTION",
        "where ID = #{id,jdbcType=BIGINT}"
    })
    @Results({
        @Result(column="ID", property="id", jdbcType=JdbcType.BIGINT, id=true),
        @Result(column="IMAGE_TYPE", property="imageType", jdbcType=JdbcType.VARCHAR),
        @Result(column="IMAGE_CONTENT", property="imageContent", jdbcType=JdbcType.BLOB)
    })
    PostAttachment selectByPrimaryKey(Long id);

    @Generated(value="org.mybatis.generator.api.MyBatisGenerator", comments="Source Table: PUBLIC.QUESTION")
    @Select({
        "select",
        "ID, IMAGE_TYPE, IMAGE_CONTENT",
        "from PUBLIC.QUESTION"
    })
    @Results({
        @Result(column="ID", property="id", jdbcType=JdbcType.BIGINT, id=true),
        @Result(column="IMAGE_TYPE", property="imageType", jdbcType=JdbcType.VARCHAR),
        @Result(column="IMAGE_CONTENT", property="imageContent", jdbcType=JdbcType.BLOB)
    })
    List<PostAttachment> selectAll();
}