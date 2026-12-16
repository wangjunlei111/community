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
        db.update("UPDATE QUESTION SET TAG='pc，攻略,PC,旧作' WHERE ID=42");
        db.update("""
                INSERT INTO POST_COMMENT(ID,POST_ID,AUTHOR_ID,BODY,CREATED_AT,REPLY_TO_ID) VALUES
                (100,42,1,'root',1,NULL),(101,42,1,'one',2,100),
                (102,42,1,'another',3,NULL),(103,42,1,'two',4,101)
                """);

        Flyway.configure().dataSource(dataSource).target("16").load().migrate();
        db.update("INSERT INTO \"user\" (ID,ACCOUNT_ID) VALUES(2,'777')");
        db.update("INSERT INTO NOTIFICATION (ACTOR_ID,RECEIVER_ID,COMMENT_ID,KIND,IS_READ) VALUES(2,1,100,'like',TRUE)");
        Flyway.configure().dataSource(dataSource).load().migrate();
        assertEquals(42L, db.queryForObject("SELECT POST_ID FROM NOTIFICATION WHERE ID=1 AND IS_READ", Long.class));
        db.update("INSERT INTO NOTIFICATION (ACTOR_ID,RECEIVER_ID,POST_ID,KIND) VALUES(2,1,42,'postlike')");
        assertEquals(2L, db.queryForObject("SELECT MAX(ID) FROM NOTIFICATION", Long.class));
        assertEquals(3, db.queryForObject("SELECT COUNT(*) FROM POST_TAG WHERE POST_ID=42", Integer.class));
        assertEquals(1, db.queryForObject("SELECT COUNT(*) FROM TAG WHERE NAME='旧作'", Integer.class));
        assertEquals(2, db.queryForObject("SELECT COUNT(*) FROM POST_COMMENT WHERE ROOT_ID IS NULL", Integer.class));
        assertEquals(2, db.queryForObject("SELECT COUNT(*) FROM POST_COMMENT WHERE ROOT_ID=100 AND NOT DELETED", Integer.class));
        assertEquals(101L, db.queryForObject("SELECT REPLY_TO_ID FROM POST_COMMENT WHERE ID=103", Long.class));
        assertEquals(4L, db.queryForObject("SELECT COMMENT_COUNT FROM QUESTION WHERE ID=42", Long.class));
    }
}
