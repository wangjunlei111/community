package com._596.community.mapper;

import com._596.community.generated.mapper.UserCrudMapper;
import com._596.community.generated.model.User;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface UserMapper extends UserCrudMapper {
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
                UPDATE SET NAME = incoming.NAME, BIO = incoming.BIO, AVATAR_URL = incoming.AVATAR_URL,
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
