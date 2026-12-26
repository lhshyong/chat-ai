package com.picosoft.assistant.autoconfigure.settings.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.picosoft.assistant.autoconfigure.settings.entity.AssistantSettingEntity;

/** Spring Data repository of the setting rows. */
public interface AssistantSettingJpaRepository extends JpaRepository<AssistantSettingEntity, String> {
}
