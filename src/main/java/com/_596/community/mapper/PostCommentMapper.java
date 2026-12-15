package com._596.community.mapper;

import com._596.community.dto.PostComment;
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
                   c.REPLY_TO_ID, recipient.NAME AS REPLY_TO_NAME
            FROM POST_COMMENT c
            JOIN QUESTION q ON q.ID = c.POST_ID
            JOIN "user" author ON author.ID = c.AUTHOR_ID
            LEFT JOIN POST_COMMENT target ON target.ID = c.REPLY_TO_ID
            LEFT JOIN "user" recipient ON recipient.ID = target.AUTHOR_ID
            """;

    // 只统计别人对当前用户帖子的评论，排除作者自己的留言。
    String RECEIVED_FILTER = """
            FROM POST_COMMENT c
            JOIN QUESTION q ON q.ID = c.POST_ID
            JOIN "user" owner ON owner.ID = q.CREATOR
            WHERE owner.ACCOUNT_ID = #{accountId} AND c.AUTHOR_ID <> q.CREATOR
            """;

    @Select("SELECT COUNT(*) FROM POST_COMMENT WHERE POST_ID = #{postId} AND REPLY_TO_ID IS NULL")
    long countRoots(@Param("postId") long postId);

    // 先分页选出顶层评论，再递归读取这些讨论串中的全部回复。
    @Select("""
            WITH RECURSIVE thread_members (COMMENT_ID) AS (
                SELECT ID FROM (
                    SELECT ID FROM POST_COMMENT
                    WHERE POST_ID = #{postId} AND REPLY_TO_ID IS NULL
                    ORDER BY ID DESC OFFSET #{offset} ROWS FETCH NEXT #{limit} ROWS ONLY
                ) roots
                UNION ALL
                SELECT child.ID FROM POST_COMMENT child
                JOIN thread_members member ON child.REPLY_TO_ID = member.COMMENT_ID
                WHERE child.POST_ID = #{postId}
            )
            """ + COMMENT_QUERY + """
            JOIN thread_members member ON c.ID = member.COMMENT_ID
            ORDER BY c.ID
            """)
    List<PostComment> findThreadPage(@Param("postId") long postId, @Param("offset") long offset,
                                     @Param("limit") int limit);

    @Select("""
            WITH RECURSIVE ancestors (COMMENT_ID, PARENT_ID) AS (
                SELECT ID, REPLY_TO_ID FROM POST_COMMENT WHERE POST_ID = #{postId} AND ID = #{commentId}
                UNION ALL
                SELECT parent.ID, parent.REPLY_TO_ID FROM POST_COMMENT parent
                JOIN ancestors child ON parent.ID = child.PARENT_ID
                WHERE parent.POST_ID = #{postId}
            )
            SELECT (SELECT COUNT(*) FROM POST_COMMENT newer
                    WHERE newer.POST_ID = #{postId} AND newer.REPLY_TO_ID IS NULL AND newer.ID > root.COMMENT_ID)
            FROM ancestors root WHERE root.PARENT_ID IS NULL
            """)
    Long countRootsBeforeComment(@Param("postId") long postId, @Param("commentId") long commentId);

    @Select(COMMENT_QUERY + "WHERE c.POST_ID = #{postId} AND c.ID = #{commentId}")
    PostComment findReplyTarget(@Param("postId") long postId, @Param("commentId") long commentId);

    @Select("SELECT COUNT(*) " + RECEIVED_FILTER)
    long countReceived(@Param("accountId") String accountId);

    @Select(COMMENT_QUERY + """
            JOIN "user" owner ON owner.ID = q.CREATOR
            WHERE owner.ACCOUNT_ID = #{accountId} AND c.AUTHOR_ID <> q.CREATOR
            ORDER BY c.ID DESC
            OFFSET #{offset} ROWS FETCH NEXT #{limit} ROWS ONLY
            """)
    List<PostComment> findReceived(@Param("accountId") String accountId, @Param("offset") long offset,
                                  @Param("limit") int limit);

    @Select("SELECT EXISTS(SELECT 1 FROM QUESTION WHERE ID = #{postId})")
    boolean postExists(@Param("postId") long postId);

    // 写入回复时在同一条 SQL 中验证目标评论属于当前帖子。
    @Select(value = """
            SELECT ID FROM FINAL TABLE (
            INSERT INTO POST_COMMENT (POST_ID, AUTHOR_ID, BODY, CREATED_AT, REPLY_TO_ID, SUBMISSION_ID)
            SELECT q.ID, u.ID, #{body}, #{createdAt}, target.ID, #{submissionId,jdbcType=OTHER}
            FROM QUESTION q
            JOIN "user" u ON u.ACCOUNT_ID = #{accountId}
            LEFT JOIN POST_COMMENT target ON target.ID = #{replyToId,jdbcType=BIGINT} AND target.POST_ID = q.ID
            WHERE q.ID = #{postId}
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
              AND c.SUBMISSION_ID = #{submissionId} AND c.BODY = #{body}
              AND c.REPLY_TO_ID IS NOT DISTINCT FROM #{replyToId,jdbcType=BIGINT}
            """)
    Long findSubmission(@Param("postId") long postId, @Param("accountId") String accountId,
                        @Param("submissionId") UUID submissionId, @Param("body") String body,
                        @Param("replyToId") Long replyToId);

    @Update("UPDATE QUESTION SET COMMENT_COUNT = COMMENT_COUNT + 1 WHERE ID = #{postId}")
    void incrementPostCount(@Param("postId") long postId);
}
