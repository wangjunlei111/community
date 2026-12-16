package com._596.community.mapper;

import com._596.community.generated.mapper.UserCrudMapper;
import com._596.community.generated.model.User;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Update;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface UserMapper extends UserCrudMapper {
    record Member(int id, String name, String bio, boolean banned) {}

    @Select("SELECT ID,NAME,BIO,BANNED FROM \"user\" WHERE ACCOUNT_ID=#{account} ORDER BY ID LIMIT 1")
    Member member(String account);

    @Update("""
            UPDATE "user" SET NAME=#{name},BIO=#{bio},LOCAL_PROFILE=TRUE,GMT_MODIFIED=#{now}
            WHERE ID=#{id} AND NOT BANNED
            """)
    int updateProfile(int id, String name, String bio, int now);

    // 登录时按 GitHub 账号 ID 更新资料，保留已有用户的 ID 和创建时间。
    @Update("""
            MERGE INTO "user" AS existing
            USING (VALUES (
                CAST(#{accountId} AS VARCHAR), LEFT(CAST(#{name} AS VARCHAR), 50),
                CAST(#{bio} AS VARCHAR), CAST(#{avatarUrl} AS VARCHAR), CAST(#{token} AS CHAR(36)),
                CAST(#{gmtCreate} AS BIGINT), CAST(#{gmtModified} AS INTEGER)
            )) AS incoming (ACCOUNT_ID, NAME, BIO, AVATAR_URL, TOKEN, GMT_CREATE, GMT_MODIFIED)
            ON existing.ACCOUNT_ID = incoming.ACCOUNT_ID
            WHEN MATCHED THEN
                UPDATE SET NAME = CASE WHEN existing.LOCAL_PROFILE THEN existing.NAME ELSE incoming.NAME END,
                           BIO = CASE WHEN existing.LOCAL_PROFILE THEN existing.BIO ELSE incoming.BIO END,
                           AVATAR_URL = incoming.AVATAR_URL,
                           GMT_MODIFIED = incoming.GMT_MODIFIED
            WHEN NOT MATCHED THEN
                INSERT (ACCOUNT_ID, NAME, BIO, AVATAR_URL, TOKEN, GMT_CREATE, GMT_MODIFIED)
                VALUES (incoming.ACCOUNT_ID, incoming.NAME, incoming.BIO, incoming.AVATAR_URL, incoming.TOKEN, incoming.GMT_CREATE, incoming.GMT_MODIFIED)
            """)
    int saveOnLogin(User user);
    default User findById(int id) {
        return selectByPrimaryKey(id);
    }
}
