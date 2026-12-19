package io.github.letengzz.forge.persistence.jdbc;

import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Uses Spring Framework 7's JdbcClient, no XML and no generated mapper required. */
@Repository
public class WidgetRowRepository {

    private final JdbcClient jdbc;

    public WidgetRowRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void initSchema() {
        jdbc.sql("""
                create table if not exists widget_row (
                    id varchar(64) primary key,
                    name varchar(120) not null
                )
                """).update();
    }

    public void insert(String id, String name) {
        jdbc.sql("insert into widget_row (id, name) values (?, ?)")
                .params(id, name).update();
    }

    public List<String> findAllNames() {
        return jdbc.sql("select name from widget_row order by name")
                .query(String.class).list();
    }
}
