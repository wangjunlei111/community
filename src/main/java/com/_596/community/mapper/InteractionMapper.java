package com._596.community.mapper;

import org.apache.ibatis.annotations.*;
import java.util.List;

@Mapper
public interface InteractionMapper {
    @Select("SELECT CREATOR FROM QUESTION WHERE ID=#{post} AND NOT DELETED FOR UPDATE")
    Integer lockPost(long post);

    @Update("UPDATE QUESTION SET DELETED=TRUE WHERE ID=#{post} AND NOT DELETED")
    void delete(long post);

    @Select("SELECT KIND FROM POST_ACTION WHERE POST_ID=#{post} AND USER_ID=#{user}")
    List<String> selected(long post, int user);

    @Update("MERGE INTO POST_ACTION(POST_ID,USER_ID,KIND) KEY(POST_ID,USER_ID,KIND) VALUES(#{post},#{user},#{kind})")
    void selectAction(long post, int user, String kind);

    @Delete("DELETE FROM POST_ACTION WHERE POST_ID=#{post} AND USER_ID=#{user} AND KIND=#{kind}")
    void unselect(long post, int user, String kind);

    @Update("""
            UPDATE QUESTION SET FOLLOW_COUNT=(SELECT COUNT(*) FROM POST_ACTION
            WHERE POST_ID=#{post} AND KIND='follow') WHERE ID=#{post}
            """)
    void syncFollowers(long post);

    record Board(long id, String name, String intro, long followers, boolean following) {}

    @Select("""
            SELECT b.TAG_ID,t.NAME,b.INTRO,COUNT(f.USER_ID),
                   COUNT(CASE WHEN f.USER_ID=#{user} THEN 1 END)>0
            FROM GAME_BOARD b JOIN TAG t ON t.ID=b.TAG_ID LEFT JOIN BOARD_FOLLOW f ON f.BOARD_ID=b.TAG_ID
            GROUP BY b.TAG_ID,t.NAME,b.INTRO ORDER BY b.TAG_ID
            """)
    List<Board> boards(int user);

    @Update("""
            MERGE INTO BOARD_FOLLOW(BOARD_ID,USER_ID) KEY(BOARD_ID,USER_ID)
            SELECT TAG_ID,#{user} FROM GAME_BOARD WHERE TAG_ID=#{board}
            """)
    int followBoard(long board, int user);

    @Delete("DELETE FROM BOARD_FOLLOW WHERE BOARD_ID=#{board} AND USER_ID=#{user}")
    void leaveBoard(long board, int user);
}
