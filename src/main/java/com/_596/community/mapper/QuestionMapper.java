package com._596.community.mapper;

import com._596.community.dto.PostImage;
import com._596.community.dto.QuestionFeedItem;
import com._596.community.dto.QuestionTag;
import com._596.community.generated.mapper.PostAttachmentMapper;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface QuestionMapper extends PostAttachmentMapper {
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
                   q.IMAGE_TYPE IS NOT NULL AS HAS_IMAGE, u.ACCOUNT_ID, q.EDITED_AT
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
                   q.IMAGE_TYPE IS NOT NULL AS HAS_IMAGE, u.ACCOUNT_ID, q.EDITED_AT
            FROM QUESTION q
            JOIN "user" u ON u.ID = q.CREATOR
            WHERE q.ID = #{id}
            """)
    QuestionFeedItem findPost(@Param("id") long id);

    // 保存时在同一条语句中验证所有权；仅在明确替换或删除时更新配图。
    @Update("""
            <script>
            UPDATE QUESTION
            SET TITLE = #{title}, DESCRIPTION = #{description}, TAG = #{tag}, EDITED_AT = #{editedAt}
            <if test="changeImage">
                , IMAGE_TYPE = #{imageType,jdbcType=VARCHAR}, IMAGE_CONTENT = #{imageContent,jdbcType=BLOB}
            </if>
            WHERE ID = #{id} AND CREATOR IN (SELECT ID FROM "user" WHERE ACCOUNT_ID = #{accountId})
            </script>
            """)
    int updateOwned(@Param("id") long id, @Param("accountId") String accountId,
                    @Param("title") String title, @Param("description") String description, @Param("tag") String tag,
                    @Param("editedAt") long editedAt, @Param("changeImage") boolean changeImage,
                    @Param("imageType") String imageType, @Param("imageContent") byte[] imageContent);

    default PostImage findImage(long id) {
        var attachment = selectByPrimaryKey(id);
        if (attachment == null || attachment.getImageType() == null) {
            return null;
        }
        return new PostImage(attachment.getImageType(), attachment.getImageContent());
    }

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
