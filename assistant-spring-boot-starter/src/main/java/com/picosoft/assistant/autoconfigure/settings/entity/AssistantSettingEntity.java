package com.picosoft.assistant.autoconfigure.settings.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * One setting as a name and value row, in the same table the JDBC store uses, so the two
 * stores can read each other's data.
 */
@Entity
@Table(name = "ai_assistant_setting")
public class AssistantSettingEntity {

    @Id
    @Column(name = "setting_name", length = 100)
    private String name;

    @Column(name = "setting_value", length = 8000)
    private String value;

    protected AssistantSettingEntity() {
    }

    public AssistantSettingEntity(String name, String value) {
        this.name = name;
        this.value = value;
    }

    public String getName() {
        return name;
    }

    public String getValue() {
        return value;
    }
}
