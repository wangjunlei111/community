package com._596.community.mapper;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface PostViewMapper {
    // 同一帖子和会话只有一条记录，达到间隔后才能刷新计数时间。
    @Update("""
            MERGE INTO POST_VIEW_WINDOW AS seen
            USING (VALUES (
                CAST(#{postId} AS BIGINT), CAST(#{viewerKey,jdbcType=BINARY} AS BINARY(32)),
                CAST(#{now} AS BIGINT), CAST(#{windowStart} AS BIGINT)
            )) AS visit (POST_ID, VIEWER_KEY, COUNTED_AT, WINDOW_START)
            ON seen.POST_ID = visit.POST_ID AND seen.VIEWER_KEY = visit.VIEWER_KEY
            WHEN MATCHED AND seen.COUNTED_AT <= visit.WINDOW_START THEN
                UPDATE SET COUNTED_AT = visit.COUNTED_AT
            WHEN NOT MATCHED THEN
                INSERT (POST_ID, VIEWER_KEY, COUNTED_AT)
                VALUES (visit.POST_ID, visit.VIEWER_KEY, visit.COUNTED_AT)
            """)
    int markVisit(@Param("postId") long postId, @Param("viewerKey") byte[] viewerKey,
                  @Param("now") long now, @Param("windowStart") long windowStart);

    @Select(value = """
            SELECT VIEW_COUNT FROM FINAL TABLE (
                UPDATE QUESTION SET VIEW_COUNT = VIEW_COUNT + 1 WHERE ID = #{postId}
            )
            """, affectData = true)
    long incrementViewCount(@Param("postId") long postId);

    @Select("SELECT VIEW_COUNT FROM QUESTION WHERE ID = #{postId}")
    long findViewCount(@Param("postId") long postId);

    @Delete("DELETE FROM POST_VIEW_WINDOW WHERE COUNTED_AT <= #{cutoff}")
    void deleteExpired(@Param("cutoff") long cutoff);
}
