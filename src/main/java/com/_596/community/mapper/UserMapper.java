package com._596.community.mapper;

import com._596.community.model.User;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Update;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Result;
import org.apache.ibatis.annotations.Results;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface UserMapper {
    @Insert("""
            INSERT INTO "user" (ACCOUNT_ID, NAME, BIO, AVATAR_URL, TOKEN, GMT_CREATE, GMT_MODIFIED)
            VALUES (#{accountId}, #{name}, #{bio}, #{avatarUrl}, #{token}, #{gmtCreate}, #{gmtModified})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "ID")
    int insert(User user);

    @Update("""
            MERGE INTO "user" AS existing
            USING (VALUES (
                CAST(#{accountId} AS VARCHAR), LEFT(CAST(#{name} AS VARCHAR), 50),
                CAST(#{bio} AS VARCHAR), CAST(#{avatarUrl} AS VARCHAR), CAST(#{token} AS CHAR(36)),
                CAST(#{gmtCreate} AS BIGINT), CAST(#{gmtModified} AS INTEGER)
            )) AS incoming (ACCOUNT_ID, NAME, BIO, AVATAR_URL, TOKEN, GMT_CREATE, GMT_MODIFIED)
            ON existing.ACCOUNT_ID = incoming.ACCOUNT_ID
            WHEN MATCHED THEN
                UPDATE SET NAME = incoming.NAME, BIO = incoming.BIO, AVATAR_URL = incoming.AVATAR_URL,
                           GMT_MODIFIED = incoming.GMT_MODIFIED
            WHEN NOT MATCHED THEN
                INSERT (ACCOUNT_ID, NAME, BIO, AVATAR_URL, TOKEN, GMT_CREATE, GMT_MODIFIED)
                VALUES (incoming.ACCOUNT_ID, incoming.NAME, incoming.BIO, incoming.AVATAR_URL, incoming.TOKEN, incoming.GMT_CREATE, incoming.GMT_MODIFIED)
            """)
    int saveOnLogin(User user);


    @Select("""
            SELECT ID, ACCOUNT_ID, NAME, BIO, AVATAR_URL, TOKEN, GMT_CREATE, GMT_MODIFIED
            FROM "user"
            WHERE ID = #{id}
            """)
    @Results({
            @Result(column = "ID", property = "id", id = true),
            @Result(column = "ACCOUNT_ID", property = "accountId"),
            @Result(column = "NAME", property = "name"),
            @Result(column = "BIO", property = "bio"),
            @Result(column = "AVATAR_URL", property = "avatarUrl"),
            @Result(column = "TOKEN", property = "token"),
            @Result(column = "GMT_CREATE", property = "gmtCreate"),
            @Result(column = "GMT_MODIFIED", property = "gmtModified")
    })
    User findById(@Param("id") int id);
}
