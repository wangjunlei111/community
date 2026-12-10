package com._596.community.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface QuestionMapper {
    @Insert("""
            INSERT INTO QUESTION (TITLE, DESCRIPTION, TAG, CREATOR, GMT_CREATE, SUBMISSION_ID)
            SELECT #{title}, #{description}, #{tag}, ID, #{createdAt}, #{submissionId}
            FROM "user"
            WHERE ACCOUNT_ID = #{accountId}
            ORDER BY ID
            FETCH FIRST 1 ROW ONLY
            """)
    int insert(@Param("title") String title, @Param("description") String description,
               @Param("tag") String tag, @Param("accountId") String accountId,
               @Param("createdAt") long createdAt, @Param("submissionId") String submissionId);
}
