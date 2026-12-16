package com._596.community.mapper;

import com._596.community.service.QuestionService.PostFields;
import org.apache.ibatis.annotations.*;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Mapper
public interface DraftMapper {
    record Draft(UUID id, String title, String description, String tag, boolean markdown, LocalDateTime modified) {}

    @Update("""
            MERGE INTO DRAFT(USER_ID,DRAFT_ID,TITLE,DESCRIPTION,TAG,MARKDOWN,MODIFIED)
            KEY(USER_ID,DRAFT_ID) VALUES(#{user},#{id},#{fields.title},#{fields.description},
            #{fields.tag},#{fields.markdown},CURRENT_TIMESTAMP)
            """)
    void save(int user, UUID id, PostFields fields);

    @Select("SELECT DRAFT_ID,TITLE,DESCRIPTION,TAG,MARKDOWN,MODIFIED FROM DRAFT WHERE USER_ID=#{user} AND DRAFT_ID=#{id}")
    Draft find(int user, UUID id);

    @Select("SELECT COUNT(*) FROM DRAFT WHERE USER_ID=#{user}")
    long count(int user);

    @Select("""
            SELECT DRAFT_ID,TITLE,LEFT(DESCRIPTION,100),TAG,MARKDOWN,MODIFIED FROM DRAFT
            WHERE USER_ID=#{user} ORDER BY MODIFIED DESC,DRAFT_ID OFFSET #{offset} ROWS FETCH NEXT 10 ROWS ONLY
            """)
    List<Draft> list(int user, long offset);

    @Delete("DELETE FROM DRAFT WHERE USER_ID=#{user} AND DRAFT_ID=#{id}")
    void remove(int user, UUID id);

    @Delete("""
            DELETE FROM DRAFT WHERE USER_ID=(SELECT CREATOR FROM QUESTION WHERE ID=#{post}) AND DRAFT_ID=#{id}
            """)
    void published(long post, UUID id);
}
