package com._596.community.mapper;

import com._596.community.dto.PostImage;
import com._596.community.dto.QuestionFeedItem;
import com._596.community.dto.QuestionTag;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface QuestionMapper {
    @Insert("""
            INSERT INTO QUESTION (TITLE, DESCRIPTION, TAG, CREATOR, GMT_CREATE, SUBMISSION_ID, IMAGE_TYPE, IMAGE_CONTENT)
            SELECT #{title}, #{description}, #{tag}, ID, #{createdAt}, #{submissionId},
                   #{imageType,jdbcType=VARCHAR}, #{imageContent,jdbcType=BLOB}
            FROM "user"
            WHERE ACCOUNT_ID = #{accountId}
            ORDER BY ID
            FETCH FIRST 1 ROW ONLY
            """)
    int insert(@Param("title") String title, @Param("description") String description,
               @Param("tag") String tag, @Param("accountId") String accountId,
               @Param("createdAt") long createdAt, @Param("submissionId") String submissionId,
               @Param("imageType") String imageType, @Param("imageContent") byte[] imageContent);

    @Select("""
            SELECT q.ID, q.TITLE, q.DESCRIPTION, q.TAG, q.GMT_CREATE,
                   q.COMMENT_COUNT, q.VIEW_COUNT, q.FOLLOW_COUNT, u.NAME, u.AVATAR_URL,
                   q.IMAGE_TYPE IS NOT NULL AS HAS_IMAGE
            FROM QUESTION q
            JOIN "user" u ON u.ID = q.CREATOR
            WHERE (#{tag,jdbcType=VARCHAR} IS NULL OR q.TAG = #{tag,jdbcType=VARCHAR})
              AND (#{accountId,jdbcType=VARCHAR} IS NULL OR u.ACCOUNT_ID = #{accountId,jdbcType=VARCHAR})
            ORDER BY q.GMT_CREATE DESC, q.ID DESC
            OFFSET #{offset} ROWS FETCH NEXT #{limit} ROWS ONLY
            """)
    List<QuestionFeedItem> findRecent(@Param("tag") String tag, @Param("accountId") String accountId,
                                      @Param("offset") long offset, @Param("limit") int limit);

    @Select("""
            SELECT COUNT(*)
            FROM QUESTION q
            JOIN "user" u ON u.ID = q.CREATOR
            WHERE (#{tag,jdbcType=VARCHAR} IS NULL OR q.TAG = #{tag,jdbcType=VARCHAR})
              AND (#{accountId,jdbcType=VARCHAR} IS NULL OR u.ACCOUNT_ID = #{accountId,jdbcType=VARCHAR})
            """)
    long countPosts(@Param("tag") String tag, @Param("accountId") String accountId);

    @Select("""
            SELECT q.ID, q.TITLE, q.DESCRIPTION, q.TAG, q.GMT_CREATE,
                   q.COMMENT_COUNT, q.VIEW_COUNT, q.FOLLOW_COUNT, u.NAME, u.AVATAR_URL,
                   q.IMAGE_TYPE IS NOT NULL AS HAS_IMAGE
            FROM QUESTION q
            JOIN "user" u ON u.ID = q.CREATOR
            WHERE q.ID = #{id}
            """)
    QuestionFeedItem findPost(@Param("id") long id);

    @Select("""
            SELECT IMAGE_TYPE, IMAGE_CONTENT
            FROM QUESTION
            WHERE ID = #{id} AND IMAGE_TYPE IS NOT NULL
            """)
    PostImage findImage(@Param("id") long id);

    @Select("""
            SELECT TAG, COUNT(*)
            FROM QUESTION
            WHERE TAG IS NOT NULL AND TRIM(TAG) <> ''
            GROUP BY TAG
            ORDER BY COUNT(*) DESC, TAG ASC
            FETCH FIRST 6 ROWS ONLY
            """)
    List<QuestionTag> findPopularTags();
}
