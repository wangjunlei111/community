package com._596.community.mapper;

import com._596.community.dto.PostComment;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;
import java.util.UUID;

@Mapper
public interface PostCommentMapper {
    String COMMENT_QUERY = """
            SELECT c.ID, c.POST_ID, q.TITLE, author.NAME, c.BODY, c.CREATED_AT,
                   c.REPLY_TO_ID, recipient.NAME AS REPLY_TO_NAME, c.ROOT_ID, c.DELETED,
                   author.AVATAR_URL, author.ID = q.CREATOR AS IS_OWNER,
                   COALESCE(author.ACCOUNT_ID = #{accountId,jdbcType=VARCHAR}, FALSE) AS IS_MINE,
                   (SELECT COUNT(*) FROM COMMENT_LIKE l WHERE l.COMMENT_ID = c.ID) AS LIKES,
                   EXISTS(SELECT 1 FROM COMMENT_LIKE l JOIN "user" u ON l.USER_ID = u.ID
                          WHERE l.COMMENT_ID = c.ID AND u.ACCOUNT_ID = #{accountId,jdbcType=VARCHAR}) AS LIKED,
                   CASE WHEN c.ROOT_ID IS NULL THEN
                       (SELECT COUNT(*) FROM POST_COMMENT r WHERE r.POST_ID = c.POST_ID
                        AND r.ROOT_ID = c.ID AND NOT r.DELETED)
                       ELSE 0 END AS REPLIES, COALESCE(target.DELETED, FALSE) AS TARGET_DELETED,c.EDITED_AT,
                   CASE WHEN c.DELETED THEN EXISTS(SELECT 1 FROM CONTENT_REPORT r
                       WHERE r.POST_ID=c.POST_ID AND r.COMMENT_ID=c.ID AND r.DECISION='remove')
                       ELSE FALSE END AS MODERATED
            FROM POST_COMMENT c
            JOIN QUESTION q ON q.ID = c.POST_ID AND NOT q.DELETED
            JOIN "user" author ON author.ID = c.AUTHOR_ID
            LEFT JOIN POST_COMMENT target ON target.ID = c.REPLY_TO_ID
            LEFT JOIN "user" recipient ON recipient.ID = target.AUTHOR_ID
            """;

    @Update("UPDATE POST_COMMENT SET BODY=#{body}, EDITED_AT=#{now} WHERE ID=#{id} AND NOT DELETED")
    void edit(long id, String body, long now);

    String MINE = " WHERE author.ACCOUNT_ID=#{accountId} AND NOT c.DELETED ";

    @Select("""
            SELECT COUNT(*) FROM POST_COMMENT c JOIN QUESTION q ON q.ID=c.POST_ID AND NOT q.DELETED
            JOIN "user" author ON author.ID=c.AUTHOR_ID
            """ + MINE)
    long countMine(String accountId);

    @Select(COMMENT_QUERY + MINE + "ORDER BY c.ID DESC OFFSET #{offset} ROWS FETCH NEXT #{limit} ROWS ONLY")
    List<PostComment> mine(String accountId, long offset, int limit);

    // 删除楼层后，有效回复仍需要一个可见的入口。列表、总数、定位共用条件。
    String ROOT_FILTER = """
            WHERE c.POST_ID = #{postId} AND c.ROOT_ID IS NULL
              AND (NOT c.DELETED OR EXISTS (SELECT 1 FROM POST_COMMENT r
                   WHERE r.POST_ID = c.POST_ID AND r.ROOT_ID = c.ID AND NOT r.DELETED))
            """;

    @Select("SELECT COUNT(*) FROM POST_COMMENT c " + ROOT_FILTER)
    long countRoots(@Param("postId") long postId);

    @Select("SELECT COUNT(*) FROM POST_COMMENT c " + ROOT_FILTER + "AND c.ID > #{rootId}")
    long countNewerRoots(@Param("postId") long postId, @Param("rootId") long rootId);

    @Select(COMMENT_QUERY + ROOT_FILTER + """
            ORDER BY c.ID DESC OFFSET #{offset} ROWS FETCH NEXT #{limit} ROWS ONLY
            """)
    List<PostComment> findRoots(@Param("postId") long postId, @Param("accountId") String accountId,
                                @Param("offset") long offset, @Param("limit") int limit);

    @Select(COMMENT_QUERY + ROOT_FILTER + "AND c.ID = #{rootId}")
    PostComment findRoot(@Param("postId") long postId, @Param("rootId") long rootId,
                         @Param("accountId") String accountId);

    String REPLY_FILTER = """
            WHERE c.POST_ID = #{postId} AND c.ROOT_ID = #{rootId} AND NOT c.DELETED
            """;

    @Select("SELECT COUNT(*) FROM POST_COMMENT c " + REPLY_FILTER + "AND c.ID < #{focus}")
    long countEarlierReplies(@Param("postId") long postId, @Param("rootId") long rootId, @Param("focus") long focus);

    @Select(COMMENT_QUERY + REPLY_FILTER + """
            ORDER BY c.ID OFFSET #{offset} ROWS FETCH NEXT #{limit} ROWS ONLY
            """)
    List<PostComment> findReplies(@Param("postId") long postId, @Param("rootId") long rootId,
                                  @Param("accountId") String accountId, @Param("offset") long offset,
                                  @Param("limit") int limit);

    @Select(COMMENT_QUERY + "WHERE c.POST_ID = #{postId} AND c.ID = #{commentId} AND NOT c.DELETED")
    PostComment findReplyTarget(@Param("postId") long postId, @Param("commentId") long commentId,
                                @Param("accountId") String accountId);

    String RECEIVED_FILTER = """
            JOIN "user" owner ON owner.ID = q.CREATOR
            WHERE owner.ACCOUNT_ID = #{accountId} AND c.AUTHOR_ID <> q.CREATOR AND NOT c.DELETED
            """;

    @Select("SELECT COUNT(*) FROM POST_COMMENT c JOIN QUESTION q ON q.ID = c.POST_ID AND NOT q.DELETED " + RECEIVED_FILTER)
    long countReceived(@Param("accountId") String accountId);

    @Select(COMMENT_QUERY + RECEIVED_FILTER + """
            ORDER BY c.ID DESC OFFSET #{offset} ROWS FETCH NEXT #{limit} ROWS ONLY
            """)
    List<PostComment> findReceived(@Param("accountId") String accountId, @Param("offset") long offset,
                                  @Param("limit") int limit);

    @Select("SELECT EXISTS(SELECT 1 FROM QUESTION WHERE ID = #{postId} AND NOT DELETED)")
    boolean postExists(@Param("postId") long postId);

    // 对同一条评论的点赞、删除和回复串行判断有效性。
    @Select("""
            SELECT AUTHOR_ID FROM POST_COMMENT
            WHERE ID = #{commentId} AND POST_ID = #{postId} AND NOT DELETED FOR UPDATE
            """)
    Integer lockAuthor(@Param("postId") long postId, @Param("commentId") long commentId);

    @Select("SELECT ID FROM \"user\" WHERE ACCOUNT_ID = #{accountId} ORDER BY ID FETCH FIRST ROW ONLY")
    Integer userId(@Param("accountId") String accountId);

    @Update("MERGE INTO COMMENT_LIKE (COMMENT_ID, USER_ID) KEY (COMMENT_ID, USER_ID) VALUES (#{id}, #{userId})")
    void like(@Param("id") long id, @Param("userId") int userId);

    @Delete("DELETE FROM COMMENT_LIKE WHERE COMMENT_ID = #{id} AND USER_ID = #{userId}")
    void unlike(@Param("id") long id, @Param("userId") int userId);

    @Select("SELECT COUNT(*) FROM COMMENT_LIKE WHERE COMMENT_ID = #{id}")
    long countLikes(@Param("id") long id);

    @Delete("DELETE FROM COMMENT_LIKE WHERE COMMENT_ID = #{id}")
    void clearLikes(@Param("id") long id);

    @Update("UPDATE POST_COMMENT SET DELETED = TRUE, BODY = '' WHERE ID = #{id}")
    void markDeleted(@Param("id") long id);

    @Update("UPDATE QUESTION SET COMMENT_COUNT = COMMENT_COUNT - 1 WHERE ID = #{postId} AND COMMENT_COUNT > 0")
    void decrementPostCount(@Param("postId") long postId);

    // 写入回复时在同一条 SQL 中验证目标评论属于当前帖子。
    @Select(value = """
            SELECT ID FROM FINAL TABLE (
            INSERT INTO POST_COMMENT (POST_ID, AUTHOR_ID, BODY, CREATED_AT, REPLY_TO_ID, SUBMISSION_ID, ROOT_ID)
            SELECT q.ID, u.ID, #{body}, #{createdAt}, target.ID, #{submissionId,jdbcType=OTHER},
                   COALESCE(target.ROOT_ID, target.ID)
            FROM QUESTION q
            JOIN "user" u ON u.ACCOUNT_ID = #{accountId}
            LEFT JOIN POST_COMMENT target ON target.ID = #{replyToId,jdbcType=BIGINT} AND target.POST_ID = q.ID AND NOT target.DELETED
            WHERE q.ID = #{postId} AND NOT q.DELETED
              AND (#{replyToId,jdbcType=BIGINT} IS NULL OR target.ID IS NOT NULL)
            ORDER BY u.ID FETCH FIRST 1 ROW ONLY
            )
            """, affectData = true)
    Long insert(@Param("postId") long postId, @Param("accountId") String accountId,
               @Param("body") String body, @Param("createdAt") long createdAt,
               @Param("replyToId") Long replyToId, @Param("submissionId") UUID submissionId);

    @Select("""
            SELECT c.ID FROM POST_COMMENT c JOIN "user" u ON u.ID = c.AUTHOR_ID
            WHERE u.ACCOUNT_ID = #{accountId} AND c.POST_ID = #{postId}
              AND NOT c.DELETED AND c.SUBMISSION_ID = #{submissionId} AND c.BODY = #{body}
              AND c.REPLY_TO_ID IS NOT DISTINCT FROM #{replyToId,jdbcType=BIGINT}
            """)
    Long findSubmission(@Param("postId") long postId, @Param("accountId") String accountId,
                        @Param("submissionId") UUID submissionId, @Param("body") String body,
                        @Param("replyToId") Long replyToId);

    @Update("UPDATE QUESTION SET COMMENT_COUNT = COMMENT_COUNT + 1 WHERE ID = #{postId}")
    void incrementPostCount(@Param("postId") long postId);
}
