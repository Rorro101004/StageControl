package com.stagecontrol;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifica arranque de contexto, migraciones Flyway (V1/V2) en PostgreSQL y conectividad Redis.
 */
@SpringBootTest
class StageControlApplicationTests {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @Test
    void contextLoadsAndInfrastructureResponds() {
        Integer gameCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM games", Integer.class);
        Integer charCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM characters", Integer.class);
        String pong = stringRedisTemplate.getConnectionFactory().getConnection().ping();

        assertThat(gameCount).isEqualTo(2);
        assertThat(charCount).isEqualTo(16);
        assertThat(pong).isEqualTo("PONG");
    }
}
