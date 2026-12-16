package com._596.community.mapper;

import org.apache.ibatis.annotations.*;
import java.util.List;

@Mapper
public interface ModerationMapper {
    record Report(long id, long postId, Long commentId, String title, String content, String reporter,
                  String reason, boolean deleted, String author) {}
    record Account(int id, String account, String name, boolean banned) {}

    @Insert("""
            INSERT INTO CONTENT_REPORT(POST_ID,COMMENT_ID,REPORTER,REASON)
            SELECT #{post},#{comment,jdbcType=BIGINT},#{reporter},#{reason}
            WHERE NOT EXISTS (SELECT 1 FROM CONTENT_REPORT WHERE POST_ID=#{post}
                AND COMMENT_ID IS NOT DISTINCT FROM #{comment,jdbcType=BIGINT} AND REPORTER=#{reporter} AND DECISION IS NULL)
            """)
    int report(long post, Long comment, int reporter, String reason);

    String QUEUE = """
            SELECT r.ID,r.POST_ID,r.COMMENT_ID,q.TITLE,LEFT(COALESCE(c.BODY,q.DESCRIPTION),300),
                   u.NAME,r.REASON,(q.DELETED OR COALESCE(c.DELETED,FALSE)),author.NAME
            FROM CONTENT_REPORT r JOIN QUESTION q ON q.ID=r.POST_ID
            LEFT JOIN POST_COMMENT c ON c.ID=r.COMMENT_ID
            JOIN "user" u ON u.ID=r.REPORTER
            JOIN "user" author ON author.ID=COALESCE(c.AUTHOR_ID,q.CREATOR)
            WHERE r.DECISION IS NULL
            """;

    @Select("SELECT COUNT(*) FROM CONTENT_REPORT WHERE DECISION IS NULL")
    long countPending();

    @Select(QUEUE + "ORDER BY r.ID OFFSET #{offset} ROWS FETCH NEXT 15 ROWS ONLY")
    List<Report> pending(long offset);

    @Select(QUEUE + "AND r.ID=#{id}")
    Report find(long id);

    @Update("""
            UPDATE CONTENT_REPORT SET DECISION=#{decision},REVIEWER=#{user},REVIEWED_AT=CURRENT_TIMESTAMP
            WHERE ID=#{id} AND DECISION IS NULL
            """)
    int review(long id, int user, String decision);

    String ACCOUNT_FILTER = """
            FROM "user" WHERE ACCOUNT_ID IS NOT NULL
            AND (#{q}='' OR ACCOUNT_ID=#{q} OR LOCATE(LOWER(#{q}),LOWER(NAME))>0)
            """;
    @Select("SELECT COUNT(*) " + ACCOUNT_FILTER)
    long countUsers(String q);

    @Select("SELECT ID,ACCOUNT_ID,NAME,BANNED " + ACCOUNT_FILTER
            + " ORDER BY BANNED DESC, ID DESC OFFSET #{offset} ROWS FETCH NEXT 15 ROWS ONLY")
    List<Account> users(String q, long offset);

    @Select("""
            SELECT ACCOUNT_ID FROM "user" WHERE ID=#{id}
            """)
    String account(int id);

    @Update("""
            UPDATE "user" SET BANNED=#{banned} WHERE ACCOUNT_ID=#{account}
            """)
    void ban(String account, boolean banned);

    @Update("UPDATE QUESTION SET PINNED=#{active} WHERE ID=#{post} AND NOT DELETED")
    int pin(long post, boolean active);

    @Update("UPDATE QUESTION SET FEATURED=#{active} WHERE ID=#{post} AND NOT DELETED")
    int feature(long post, boolean active);
}
