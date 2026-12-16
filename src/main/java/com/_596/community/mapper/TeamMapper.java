package com._596.community.mapper;

import org.apache.ibatis.annotations.*;
import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface TeamMapper {
    record Team(String game, int members, int capacity, LocalDateTime startsAt, String rankRequirement, boolean closed) {
        public String state() {
            if (closed || !startsAt.isAfter(LocalDateTime.now())) return "已结束";
            return members >= capacity ? "已满员" : "招募中";
        }
        public boolean open() { return state().equals("招募中"); }
    }
    record Application(int userId, String name, String status) {
        public String label() {
            return switch (status) {
                case "accepted" -> "已加入";
                case "declined" -> "未通过";
                default -> "待审核";
            };
        }
    }

    @Insert("""
            INSERT INTO TEAM(POST_ID,GAME,MEMBERS,CAPACITY,STARTS_AT,RANK_REQUIREMENT)
            VALUES(#{post},#{team.game},#{team.members},#{team.capacity},#{team.startsAt},#{team.rankRequirement})
            """)
    void create(long post, Team team);

    @Select("SELECT GAME,MEMBERS,CAPACITY,STARTS_AT,RANK_REQUIREMENT,CLOSED FROM TEAM WHERE POST_ID=#{post}")
    Team find(long post);

    @Select("""
            SELECT a.USER_ID,u.NAME,a.STATUS FROM TEAM_APPLICATION a JOIN "user" u ON u.ID=a.USER_ID
            WHERE a.POST_ID=#{post} AND (#{owner} OR a.USER_ID=#{user}) ORDER BY a.APPLIED_AT
            """)
    List<Application> applications(long post, int user, boolean owner);

    @Insert("""
            INSERT INTO TEAM_APPLICATION(POST_ID,USER_ID)
            SELECT #{post},#{user} WHERE NOT EXISTS
            (SELECT 1 FROM TEAM_APPLICATION WHERE POST_ID=#{post} AND USER_ID=#{user})
            """)
    int apply(long post, int user);

    @Update("""
            UPDATE TEAM_APPLICATION SET STATUS=#{status}
            WHERE POST_ID=#{post} AND USER_ID=#{user} AND STATUS='pending'
            """)
    int decide(long post, int user, String status);

    @Update("UPDATE TEAM SET MEMBERS=MEMBERS+1 WHERE POST_ID=#{post} AND MEMBERS<CAPACITY AND NOT CLOSED")
    int joinTeam(long post);

    @Update("UPDATE TEAM SET CLOSED=TRUE WHERE POST_ID=#{post}")
    void close(long post);
}
