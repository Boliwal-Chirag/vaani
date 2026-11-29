package com.vaani.service;

import com.vaani.ai.LlmService;
import com.vaani.config.MutableClock;
import com.vaani.config.SeedConfig;
import com.vaani.config.TenantContext;
import com.vaani.dto.DemoResponseDto;
import com.vaani.exception.ApiException;
import org.springframework.http.HttpStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.sql.DataSource;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;

@Service
@Profile("demo")
public class DemoService {

    private static final Logger log = LoggerFactory.getLogger(DemoService.class);

    private final MutableClock clock;
    private final LlmService llmService;
    private final DataSource dataSource;
    private final JdbcTemplate jdbcTemplate;

    public DemoService(MutableClock clock, LlmService llmService, DataSource dataSource, JdbcTemplate jdbcTemplate) {
        this.clock = clock;
        this.llmService = llmService;
        this.dataSource = dataSource;
        this.jdbcTemplate = jdbcTemplate;
    }

    public DemoResponseDto advanceDay() {
        ensureDemoIsolated(false);
        clock.advance(Duration.ofDays(1));
        OffsetDateTime now = OffsetDateTime.now(clock);
        String formatted = DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(now.atZoneSameInstant(clock.getZone()));
        return new DemoResponseDto(formatted);
    }

    @Transactional
    public DemoResponseDto reset() {
        ensureDemoIsolated(true);
        log.info("Resetting demo database, clock, and conversation history...");

        // 1. Wipe all business tables
        jdbcTemplate.execute("TRUNCATE TABLE audit_logs, stock_movements, sale_items, payments, sales, tasks, assistant_actions, products, customers, businesses CASCADE");

        // 2. Re-run exact seed
        ResourceDatabasePopulator populator = new ResourceDatabasePopulator(new ClassPathResource("db/migration/V2__seed.sql"));
        populator.execute(dataSource);

        // 3. Reset clock
        clock.reset();

        // 4. Clear in-memory conversation history
        llmService.clearAllHistory();

        OffsetDateTime now = OffsetDateTime.now(clock);
        String formatted = DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(now.atZoneSameInstant(clock.getZone()));
        return new DemoResponseDto(formatted);
    }

    private void ensureDemoIsolated(boolean resetting) {
        Integer businesses = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM businesses", Integer.class);
        Integer users = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM app_users", Integer.class);
        if (!SeedConfig.BIZ_ID.equals(TenantContext.businessId()) || businesses == null || businesses != 1
                || (resetting && users != null && users > 0)) {
            throw new ApiException("DEMO_ACTION_DISABLED", "Demo controls are disabled when multiple or signed-in shops are present.", HttpStatus.CONFLICT);
        }
    }
}
