package io.github.letengzz.forge.persistence.jpa;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "widget_entity")
public class WidgetEntity {

    @Id
    private String id;

    private String name;

    protected WidgetEntity() {
    }

    public WidgetEntity(String id, String name) {
        this.id = id;
        this.name = name;
    }

    public String id() {
        return id;
    }

    public String name() {
        return name;
    }
}
