package com._596.community.mapper;

import org.apache.ibatis.annotations.*;
import java.util.List;

@Mapper
public interface TagMapper {
    record Tag(long id, String name, String category) {}
    record Related(long id, String title, long score) {}

    @Select("SELECT ID, NAME, CATEGORY FROM TAG ORDER BY ID")
    List<Tag> catalog();

    @Delete("DELETE FROM POST_TAG WHERE POST_ID=#{id}")
    void clear(long id);

    @Insert("""
            <script>
            INSERT INTO POST_TAG(POST_ID,TAG_ID) SELECT #{id},ID FROM TAG WHERE NAME IN
            <foreach collection="names" item="name" open="(" separator="," close=")">#{name}</foreach>
            </script>
            """)
    void link(@Param("id") long id, @Param("names") List<String> names);

    @Select("""
            SELECT q.ID, q.TITLE, SUM(t.WEIGHT) AS SCORE FROM POST_TAG a
            JOIN POST_TAG b ON b.TAG_ID=a.TAG_ID AND b.POST_ID<>a.POST_ID
            JOIN TAG t ON t.ID=a.TAG_ID JOIN QUESTION q ON q.ID=b.POST_ID
            WHERE NOT q.DELETED AND a.POST_ID=#{id} GROUP BY q.ID,q.TITLE,q.GMT_CREATE
            ORDER BY SCORE DESC,q.GMT_CREATE DESC,q.ID DESC FETCH FIRST 5 ROWS ONLY
            """)
    List<Related> related(long id);
}
