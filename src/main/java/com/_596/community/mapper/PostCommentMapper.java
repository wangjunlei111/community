package com._596.community.mapper;

import com._596.community.dto.PostComment;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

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

    @Select(COMMENT_QUERY + "WHERE c.POST_ID = #{postId} ORDER BY c.ID")
    List<PostComment> findForPost(@Param("postId") long postId);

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

    // 写入回复时在同一条 SQL 中验证目标评论属于当前帖子。
    @Insert("""
            INSERT INTO POST_COMMENT (POST_ID, AUTHOR_ID, BODY, CREATED_AT, REPLY_TO_ID)
            SELECT q.ID, u.ID, #{body}, #{createdAt}, target.ID
            FROM QUESTION q
            JOIN "user" u ON u.ACCOUNT_ID = #{accountId}
            LEFT JOIN POST_COMMENT target ON target.ID = #{replyToId,jdbcType=BIGINT} AND target.POST_ID = q.ID
            WHERE q.ID = #{postId}
              AND (#{replyToId,jdbcType=BIGINT} IS NULL OR target.ID IS NOT NULL)
            ORDER BY u.ID FETCH FIRST 1 ROW ONLY
            """)
    int insert(@Param("postId") long postId, @Param("accountId") String accountId,
               @Param("body") String body, @Param("createdAt") long createdAt,
               @Param("replyToId") Long replyToId);

    @Update("UPDATE QUESTION SET COMMENT_COUNT = COMMENT_COUNT + 1 WHERE ID = #{postId}")
    void incrementPostCount(@Param("postId") long postId);
}
