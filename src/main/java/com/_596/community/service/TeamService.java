package com._596.community.service;

import com._596.community.exception.ErrorCode;
import com._596.community.exception.PageException;
import com._596.community.mapper.NotificationMapper;
import com._596.community.mapper.TeamMapper;
import com._596.community.mapper.TeamMapper.Team;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;

@Service
@lombok.extern.slf4j.Slf4j
@RequiredArgsConstructor
public class TeamService {
    private final InteractionService interactions;
    private final TeamMapper teams;
    private final NotificationMapper notices;

    // 数字与时间暂按字符串绑定，填错时仍可原样回显发布表单。
    public record Recruitment(Boolean recruit, String game, String members, String capacity, String startsAt, String rank) {
        public Team validate() {
            if (!Boolean.TRUE.equals(recruit)) return null;
            try {
                int count = Integer.parseInt(members);
                int limit = Integer.parseInt(capacity);
                LocalDateTime start = LocalDateTime.parse(startsAt == null ? "" : startsAt);
                if (game != null && !game.isBlank() && game.length() <= 50 && count >= 1 && count < limit
                        && limit <= 100 && start.isAfter(LocalDateTime.now()) && (rank == null || rank.length() <= 60)) {
                    return new Team(game.strip(), count, limit, start, rank == null || rank.isBlank() ? "不限" : rank.strip(), false);
                }
            } catch (NumberFormatException | DateTimeParseException invalid) {
                throw new IllegalArgumentException("请填写组队人数和开始时间。");
            }
            throw new IllegalArgumentException("请填写游戏名称和未来的时间，当前人数至少 1 人且小于目标人数，最多 100 人。");
        }
    }

    private Team require(long post) {
        Team team = teams.find(post);
        if (team == null) throw new PageException(ErrorCode.NOT_FOUND);
        return team;
    }

    @Transactional
    public void apply(long post, int user) {
        int owner = interactions.lock(post);
        if (owner == user) throw new PageException(ErrorCode.FORBIDDEN);
        if (!require(post).open()) throw new PageException(ErrorCode.TEAM_CLOSED);
        if (teams.apply(post, user) == 1) {
            notices.event(post, owner, user, "apply");
            log.info("team.apply post={} actor={}", post, user);
        }
    }

    @Transactional
    public void decide(long post, int owner, int applicant, boolean accept) {
        if (interactions.lock(post) != owner) throw new PageException(ErrorCode.FORBIDDEN);
        Team team = require(post);
        if (accept && !team.open()) throw new PageException(ErrorCode.TEAM_CLOSED);
        String status = accept ? "accepted" : "declined";
        if (teams.decide(post, applicant, status) != 1) throw new PageException(ErrorCode.REQUEST_FAILED);
        if (accept && teams.joinTeam(post) != 1) throw new PageException(ErrorCode.TEAM_CLOSED);
        notices.event(post, applicant, owner, status);
        log.info("team.review post={} applicant={} result={} members={}", post, applicant, status, team.members() + (accept ? 1 : 0));
    }

    @Transactional
    public void close(long post, int owner) {
        if (interactions.lock(post) != owner) throw new PageException(ErrorCode.FORBIDDEN);
        require(post);
        teams.close(post);
    }
}
