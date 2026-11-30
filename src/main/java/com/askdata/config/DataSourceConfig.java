package com.askdata.config;

import javax.sql.DataSource;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

import com.zaxxer.hikari.HikariDataSource;

/**
 * Two connection pools to the same database, logged in as two different users.
 *
 * <ul>
 *   <li>query pool: user ASKDATA_RO, which only has SELECT on the business tables.
 *       All model-generated SQL runs here.</li>
 *   <li>owner pool: user ASKDATA, which owns the tables and QUERY_AUDIT_PKG.
 *       Used for the data dictionary, the audit log, history and stats.</li>
 * </ul>
 */
@Configuration
public class DataSourceConfig {

    @Bean
    @ConfigurationProperties("askdata.query-datasource")
    public HikariDataSource queryDataSource() {
        HikariDataSource ds = new HikariDataSource();
        ds.setPoolName("query-ro");
        return ds;
    }

    @Bean
    @ConfigurationProperties("askdata.owner-datasource")
    public HikariDataSource ownerDataSource() {
        HikariDataSource ds = new HikariDataSource();
        ds.setPoolName("owner");
        return ds;
    }

    @Bean
    public JdbcTemplate queryJdbcTemplate(@Qualifier("queryDataSource") DataSource dataSource,
                                          AskDataProperties props) {
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        jdbc.setMaxRows(props.maxRows());
        jdbc.setQueryTimeout(props.queryTimeoutSeconds());
        return jdbc;
    }

    @Bean
    public JdbcTemplate ownerJdbcTemplate(@Qualifier("ownerDataSource") DataSource dataSource) {
        return new JdbcTemplate(dataSource);
    }
}
