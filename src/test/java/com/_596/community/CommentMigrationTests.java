package com._596.community;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import static org.junit.jupiter.api.Assertions.*;

class CommentMigrationTests {
    @Test
    void upgradesExistingNestedRepliesWithoutChangingTargets() {
        var dataSource = new DriverManagerDataSource("jdbc:h2:mem:upgrade_threads;DB_CLOSE_DELAY=-1", "sa", "");
        Flyway.configure().dataSource(dataSource).target("12").load().migrate();
        var db = new JdbcTemplate(dataSource);
        db.update("INSERT INTO \"user\" (ID, ACCOUNT_ID) VALUES (1, '596')");
        db.update("INSERT INTO QUESTION(ID,TITLE,DESCRIPTION,CREATOR,GMT_CREATE,COMMENT_COUNT) VALUES(42,'t','body',1,1,4)");
        db.update("""
                INSERT INTO POST_COMMENT(ID,POST_ID,AUTHOR_ID,BODY,CREATED_AT,REPLY_TO_ID) VALUES
                (100,42,1,'root',1,NULL),(101,42,1,'one',2,100),
                (102,42,1,'another',3,NULL),(103,42,1,'two',4,101)
                """);

        Flyway.configure().dataSource(dataSource).load().migrate();
        assertEquals(2, db.queryForObject("SELECT COUNT(*) FROM POST_COMMENT WHERE ROOT_ID IS NULL", Integer.class));
        assertEquals(2, db.queryForObject("SELECT COUNT(*) FROM POST_COMMENT WHERE ROOT_ID=100 AND NOT DELETED", Integer.class));
        assertEquals(101L, db.queryForObject("SELECT REPLY_TO_ID FROM POST_COMMENT WHERE ID=103", Long.class));
        assertEquals(4L, db.queryForObject("SELECT COMMENT_COUNT FROM QUESTION WHERE ID=42", Long.class));
    }
}
