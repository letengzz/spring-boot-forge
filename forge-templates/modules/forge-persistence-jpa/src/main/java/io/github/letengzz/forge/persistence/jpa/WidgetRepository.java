package io.github.letengzz.forge.persistence.jpa;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WidgetRepository extends JpaRepository<WidgetEntity, String> {

    List<WidgetEntity> findByName(String name);
}
