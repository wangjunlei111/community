package com._596.community.generated.mapper;

import com._596.community.generated.model.User;
import jakarta.annotation.Generated;
import java.util.List;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Result;
import org.apache.ibatis.annotations.Results;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.apache.ibatis.type.JdbcType;

public interface UserCrudMapper {
    @Generated(value="org.mybatis.generator.api.MyBatisGenerator", comments="Source Table: PUBLIC.user")
    @Delete({
        "delete from \"PUBLIC\".\"user\"",
        "where ID = #{id,jdbcType=INTEGER}"
    })
    int deleteByPrimaryKey(Integer id);

    @Generated(value="org.mybatis.generator.api.MyBatisGenerator", comments="Source Table: PUBLIC.user")
    @Insert({
        "insert into \"PUBLIC\".\"user\" (ACCOUNT_ID, NAME, ",
        "TOKEN, GMT_CREATE, GMT_MODIFIED, ",
        "BIO, AVATAR_URL)",
        "values (#{accountId,jdbcType=VARCHAR}, #{name,jdbcType=VARCHAR}, ",
        "#{token,jdbcType=CHAR}, #{gmtCreate,jdbcType=BIGINT}, #{gmtModified,jdbcType=INTEGER}, ",
        "#{bio,jdbcType=VARCHAR}, #{avatarUrl,jdbcType=VARCHAR})"
    })
    @Options(useGeneratedKeys=true, keyProperty="id", keyColumn="ID")
    int insert(User row);

    @Generated(value="org.mybatis.generator.api.MyBatisGenerator", comments="Source Table: PUBLIC.user")
    @Select({
        "select",
        "ID, ACCOUNT_ID, NAME, TOKEN, GMT_CREATE, GMT_MODIFIED, BIO, AVATAR_URL",
        "from \"PUBLIC\".\"user\"",
        "where ID = #{id,jdbcType=INTEGER}"
    })
    @Results({
        @Result(column="ID", property="id", jdbcType=JdbcType.INTEGER, id=true),
        @Result(column="ACCOUNT_ID", property="accountId", jdbcType=JdbcType.VARCHAR),
        @Result(column="NAME", property="name", jdbcType=JdbcType.VARCHAR),
        @Result(column="TOKEN", property="token", jdbcType=JdbcType.CHAR),
        @Result(column="GMT_CREATE", property="gmtCreate", jdbcType=JdbcType.BIGINT),
        @Result(column="GMT_MODIFIED", property="gmtModified", jdbcType=JdbcType.INTEGER),
        @Result(column="BIO", property="bio", jdbcType=JdbcType.VARCHAR),
        @Result(column="AVATAR_URL", property="avatarUrl", jdbcType=JdbcType.VARCHAR)
    })
    User selectByPrimaryKey(Integer id);

    @Generated(value="org.mybatis.generator.api.MyBatisGenerator", comments="Source Table: PUBLIC.user")
    @Select({
        "select",
        "ID, ACCOUNT_ID, NAME, TOKEN, GMT_CREATE, GMT_MODIFIED, BIO, AVATAR_URL",
        "from \"PUBLIC\".\"user\""
    })
    @Results({
        @Result(column="ID", property="id", jdbcType=JdbcType.INTEGER, id=true),
        @Result(column="ACCOUNT_ID", property="accountId", jdbcType=JdbcType.VARCHAR),
        @Result(column="NAME", property="name", jdbcType=JdbcType.VARCHAR),
        @Result(column="TOKEN", property="token", jdbcType=JdbcType.CHAR),
        @Result(column="GMT_CREATE", property="gmtCreate", jdbcType=JdbcType.BIGINT),
        @Result(column="GMT_MODIFIED", property="gmtModified", jdbcType=JdbcType.INTEGER),
        @Result(column="BIO", property="bio", jdbcType=JdbcType.VARCHAR),
        @Result(column="AVATAR_URL", property="avatarUrl", jdbcType=JdbcType.VARCHAR)
    })
    List<User> selectAll();

    @Generated(value="org.mybatis.generator.api.MyBatisGenerator", comments="Source Table: PUBLIC.user")
    @Update({
        "update \"PUBLIC\".\"user\"",
        "set ACCOUNT_ID = #{accountId,jdbcType=VARCHAR},",
          "NAME = #{name,jdbcType=VARCHAR},",
          "TOKEN = #{token,jdbcType=CHAR},",
          "GMT_CREATE = #{gmtCreate,jdbcType=BIGINT},",
          "GMT_MODIFIED = #{gmtModified,jdbcType=INTEGER},",
          "BIO = #{bio,jdbcType=VARCHAR},",
          "AVATAR_URL = #{avatarUrl,jdbcType=VARCHAR}",
        "where ID = #{id,jdbcType=INTEGER}"
    })
    int updateByPrimaryKey(User row);
}