package com._596.community.mapper;

import com._596.community.dto.PostImage;
import com._596.community.dto.FeedFilter;
import com._596.community.dto.QuestionFeedItem;
import com._596.community.dto.QuestionTag;
import com._596.community.generated.mapper.PostAttachmentMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface QuestionMapper extends PostAttachmentMapper {
    @Select(value = """
            SELECT ID FROM FINAL TABLE (
            INSERT INTO QUESTION (TITLE, DESCRIPTION, TAG, CREATOR, GMT_CREATE, SUBMISSION_ID, IMAGE_TYPE, IMAGE_KEY, MARKDOWN)
            SELECT #{title}, #{description}, #{tag}, ID, #{createdAt}, #{submissionId},
                   #{imageType,jdbcType=VARCHAR}, #{imageKey,jdbcType=VARCHAR}, #{markdown}
            FROM "user"
            WHERE ACCOUNT_ID = #{accountId}
            ORDER BY ID
            FETCH FIRST 1 ROW ONLY)
            """, affectData = true)
    Long insert(@Param("title") String title, @Param("description") String description,
               @Param("tag") String tag, @Param("accountId") String accountId,
               @Param("createdAt") long createdAt, @Param("submissionId") String submissionId,
               @Param("imageType") String imageType, @Param("imageKey") String imageKey,
               @Param("markdown") boolean markdown);

    String LIKES = "(SELECT COUNT(*) FROM POST_ACTION a WHERE a.POST_ID=q.ID AND a.KIND='like')";
    String SAVES = "(SELECT COUNT(*) FROM POST_ACTION a WHERE a.POST_ID=q.ID AND a.KIND='favorite')";
    // 每过一个完整的 24 小时增加一个分母单位，同一时间段内按原始分数排序。
    String AGE = "FLOOR(GREATEST(0, EXTRACT(EPOCH FROM CURRENT_TIMESTAMP)*1000-q.GMT_CREATE)/86400000.0)";
    String SCORE = "(q.VIEW_COUNT + q.COMMENT_COUNT*5 + 3*" + LIKES + " + 8*" + SAVES + ") / (1.0 + " + AGE + ")";

    String POST_QUERY = """
            SELECT q.ID, q.TITLE, q.DESCRIPTION, q.TAG, q.GMT_CREATE,
                   q.COMMENT_COUNT, q.VIEW_COUNT, q.FOLLOW_COUNT, u.NAME, u.AVATAR_URL,
                   q.IMAGE_TYPE IS NOT NULL AS HAS_IMAGE, u.ACCOUNT_ID, q.EDITED_AT, q.MARKDOWN,
                   q.PINNED,q.FEATURED,
            """ + LIKES + " AS LIKES," + SAVES + """
                   AS FAVORITES, (SELECT COUNT(*) FROM POST_IMAGE i WHERE i.POST_ID=q.ID) AS EXTRA_IMAGES,
                   EXISTS(SELECT 1 FROM TEAM tm WHERE tm.POST_ID=q.ID) AS RECRUITMENT
            FROM QUESTION q
            JOIN "user" u ON u.ID = q.CREATOR
            """;

    String MATCH = "(LOCATE(#{term}, LOWER(q.TITLE))>0 OR LOCATE(#{term}, LOWER(q.DESCRIPTION))>0)";
    String POST_FILTER = """
            WHERE NOT q.DELETED
            <foreach collection="filter.tags" item="tag">
                AND (q.TAG = #{tag} OR EXISTS (SELECT 1 FROM POST_TAG pt JOIN TAG t ON t.ID=pt.TAG_ID
                     WHERE pt.POST_ID=q.ID AND t.NAME=#{tag}))
            </foreach>
            <if test="filter.board != null">
                AND EXISTS(SELECT 1 FROM POST_TAG b WHERE b.POST_ID=q.ID AND b.TAG_ID=#{filter.board})
            </if>
            <foreach collection="filter.terms" item="term" open="AND (" separator=" OR " close=")">
            """ + MATCH + """
            </foreach>
            <if test="filter.sort == 'featured'">AND q.FEATURED</if>
            <if test="filter.since != 0">AND q.GMT_CREATE >= #{filter.since}</if>
            <choose>
                <when test="filter.saved != null">
                    AND EXISTS(SELECT 1 FROM POST_ACTION a JOIN "user" member ON member.ID=a.USER_ID
                        WHERE a.POST_ID=q.ID AND a.KIND=#{filter.saved} AND member.ACCOUNT_ID=#{filter.account})
                </when>
                <when test="filter.account != null">AND u.ACCOUNT_ID=#{filter.account}</when>
            </choose>
            """;

    @Select("<script>" + POST_QUERY + POST_FILTER + """
            ORDER BY
            <if test="filter.terms.size > 1">
                <foreach collection="filter.terms" item="term" separator=" + " open="(" close=") DESC,">
                    CASE WHEN
            """ + " " + MATCH + """
                    THEN 1 ELSE 0 END
                </foreach>
            </if>
            <if test="filter.account == null and filter.since == 0">q.PINNED DESC,</if>
            <if test="filter.sort == 'hot'">
            """ + SCORE + """
                DESC,
            </if>
            q.GMT_CREATE DESC, q.ID DESC
            OFFSET #{offset} ROWS FETCH NEXT #{limit} ROWS ONLY
            </script>
            """)
    List<QuestionFeedItem> findRecent(@Param("filter") FeedFilter filter, long offset, int limit);

    @Select("""
            <script>SELECT COUNT(*) FROM QUESTION q JOIN "user" u ON u.ID=q.CREATOR
            """ + POST_FILTER + "</script>")
    long countPosts(@Param("filter") FeedFilter filter);

    @Select(POST_QUERY + "WHERE q.ID = #{id} AND NOT q.DELETED")
    QuestionFeedItem findPost(@Param("id") long id);

    @Select("SELECT COMMENT_COUNT FROM QUESTION WHERE ID = #{id}")
    long findCommentCount(@Param("id") long id);

    // 保存时在同一条语句中验证所有权；仅在明确替换或删除时更新配图。
    @Update("""
            <script>
            UPDATE QUESTION
            SET MARKDOWN = #{markdown}, TITLE = #{title}, DESCRIPTION = #{description}, TAG = #{tag}, EDITED_AT = #{editedAt}
            <if test="changeImage">
                , IMAGE_TYPE = #{imageType,jdbcType=VARCHAR}, IMAGE_CONTENT = NULL, IMAGE_KEY = #{imageKey,jdbcType=VARCHAR}
            </if>
            WHERE ID = #{id} AND NOT DELETED AND CREATOR IN (SELECT ID FROM "user" WHERE ACCOUNT_ID = #{accountId})
            </script>
            """)
    int updateOwned(@Param("id") long id, @Param("accountId") String accountId,
                    @Param("title") String title, @Param("description") String description, @Param("tag") String tag,
                    @Param("editedAt") long editedAt, @Param("changeImage") boolean changeImage,
                    @Param("imageType") String imageType, @Param("imageKey") String imageKey,
               @Param("markdown") boolean markdown);

    @Select("SELECT EXISTS(SELECT 1 FROM QUESTION WHERE ID=#{id} AND NOT DELETED)")
    boolean visible(long id);

    @Insert("""
            INSERT INTO POST_IMAGE(POST_ID,SLOT,MIME,IMAGE_KEY) VALUES(#{post},#{slot},#{mime},#{key})
            """)
    void addImage(long post, int slot, String mime, String key);

    @Delete("DELETE FROM POST_IMAGE WHERE POST_ID=#{post}")
    void clearImages(long post);

    @Select("""
            SELECT i.MIME,i.CONTENT FROM POST_IMAGE i JOIN QUESTION q ON q.ID=i.POST_ID
            WHERE i.POST_ID=#{post} AND i.SLOT=#{slot} AND NOT q.DELETED
            """)
    PostImage extraImage(long post, int slot);

    default PostImage findImage(long id) {
        var attachment = selectByPrimaryKey(id);
        if (attachment == null || attachment.getImageType() == null) {
            return null;
        }
        return new PostImage(attachment.getImageType(), attachment.getImageContent());
    }

    @Select("""
            SELECT t.NAME, COUNT(*) FROM POST_TAG pt JOIN TAG t ON t.ID=pt.TAG_ID
            JOIN QUESTION q ON q.ID=pt.POST_ID AND NOT q.DELETED
            GROUP BY t.NAME ORDER BY COUNT(*) DESC, t.NAME
            FETCH FIRST 6 ROWS ONLY
            """)
    List<QuestionTag> findPopularTags();
}
