package com._596.community.mapper;

import org.apache.ibatis.annotations.*;
import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface NotificationMapper {
    record Notice(long id, long postId, Long commentId, String actor, String title,
                  String excerpt, String kind, boolean seen, LocalDateTime created) {
        public String message() {
            return switch (kind) {
                case "like" -> "赞了你的评论";
                case "postlike" -> "赞了你的帖子";
                case "follow" -> "评论了你关注的帖子";
                case "apply" -> "申请加入你的队伍";
                case "accepted" -> "通过了你的组队申请";
                case "declined" -> "婉拒了你的组队申请";
                default -> "回复了你";
            };
        }
    }

    // 一级评论通知楼主，楼中楼只通知直接回复对象。
    @Insert("""
            INSERT INTO NOTIFICATION(RECEIVER_ID, ACTOR_ID, COMMENT_ID, KIND, POST_ID)
            SELECT COALESCE(parent.AUTHOR_ID,q.CREATOR), c.AUTHOR_ID, c.ID, 'reply', c.POST_ID
            FROM POST_COMMENT c JOIN QUESTION q ON c.POST_ID=q.ID
            LEFT JOIN POST_COMMENT parent ON c.REPLY_TO_ID=parent.ID
            WHERE c.ID=#{id} AND c.AUTHOR_ID<>COALESCE(parent.AUTHOR_ID,q.CREATOR)
            """)
    void reply(long id);

    // 调用方已锁住评论行，重复点赞不重置已读状态。
    @Insert("""
            INSERT INTO NOTIFICATION(RECEIVER_ID, ACTOR_ID, COMMENT_ID, KIND, POST_ID)
            SELECT #{receiver}, #{actor}, #{id}, 'like', #{post} WHERE NOT EXISTS (
                SELECT 1 FROM NOTIFICATION WHERE COMMENT_ID=#{id} AND KIND='like' AND ACTOR_ID=#{actor})
            """)
    void like(long post, int receiver, int actor, long id);

    @Delete("DELETE FROM NOTIFICATION WHERE COMMENT_ID=#{id} AND ACTOR_ID=#{actor} AND KIND='like'")
    void unlike(int actor, long id);

    @Delete("DELETE FROM NOTIFICATION WHERE COMMENT_ID=#{id}")
    void remove(long id);

    @Insert("""
            INSERT INTO NOTIFICATION(RECEIVER_ID, ACTOR_ID, COMMENT_ID, KIND, POST_ID)
            SELECT a.USER_ID,c.AUTHOR_ID,c.ID,'follow',c.POST_ID
            FROM POST_COMMENT c JOIN POST_ACTION a ON a.POST_ID=c.POST_ID AND a.KIND='follow'
            WHERE c.ID=#{id} AND a.USER_ID<>c.AUTHOR_ID
              AND NOT EXISTS(SELECT 1 FROM NOTIFICATION n WHERE n.COMMENT_ID=c.ID AND n.RECEIVER_ID=a.USER_ID)
            """)
    void followers(long id);

    @Insert("""
            INSERT INTO NOTIFICATION(RECEIVER_ID,ACTOR_ID,POST_ID,KIND)
            SELECT #{receiver},#{actor},#{post},#{kind} WHERE NOT EXISTS (
                SELECT 1 FROM NOTIFICATION WHERE RECEIVER_ID=#{receiver} AND ACTOR_ID=#{actor}
                AND POST_ID=#{post} AND KIND=#{kind})
            """)
    void event(long post, int receiver, int actor, String kind);

    @Delete("DELETE FROM NOTIFICATION WHERE POST_ID=#{post} AND ACTOR_ID=#{actor} AND KIND='postlike'")
    void unlikePost(long post, int actor);

    @Delete("DELETE FROM NOTIFICATION WHERE POST_ID=#{post}")
    void removePost(long post);

    String OWN = " RECEIVER_ID=(SELECT MIN(ID) FROM \"user\" WHERE ACCOUNT_ID=#{account}) ";
    String FILTER = OWN + """
            AND (#{kind}='all' OR n.KIND=#{kind}
              OR (#{kind}='like' AND n.KIND='postlike')
              OR (#{kind}='team' AND n.KIND IN ('apply','accepted','declined')))
            """;
    String QUERY = """
            SELECT n.ID,n.POST_ID,c.ID AS COMMENT_ID,u.NAME,q.TITLE,LEFT(c.BODY,100),
                   n.KIND,n.IS_READ,n.CREATED_AT
            FROM NOTIFICATION n LEFT JOIN POST_COMMENT c ON c.ID=n.COMMENT_ID
            JOIN QUESTION q ON n.POST_ID=q.ID JOIN "user" u ON u.ID=n.ACTOR_ID WHERE
            """;

    @Select("SELECT COUNT(*) FROM NOTIFICATION WHERE " + OWN + "AND NOT IS_READ")
    long unread(String account);

    @Select("SELECT COUNT(*) FROM NOTIFICATION n WHERE " + FILTER)
    long count(String account, String kind);

    @Select(QUERY + FILTER + " ORDER BY n.ID DESC OFFSET #{offset} ROWS FETCH NEXT #{size} ROWS ONLY")
    List<Notice> list(String account, String kind, long offset, int size);

    @Select(QUERY + OWN + "AND n.ID=#{id}")
    Notice find(String account, long id);

    @Update("UPDATE NOTIFICATION SET IS_READ=TRUE WHERE " + OWN + "AND ID=#{id}")
    int read(String account, long id);

    @Update("UPDATE NOTIFICATION SET IS_READ=TRUE WHERE " + OWN + "AND NOT IS_READ")
    void readAll(String account);
}
