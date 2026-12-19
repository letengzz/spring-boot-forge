package io.github.letengzz.forge.persistence.flex;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.Table;

@Table("widget_record")
public class WidgetRecord {

    @Id
    private String id;

    private String name;

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }
}
