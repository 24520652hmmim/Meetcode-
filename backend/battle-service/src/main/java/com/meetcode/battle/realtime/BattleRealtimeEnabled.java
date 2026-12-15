package com.meetcode.battle.realtime;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@ConditionalOnProperty(prefix = "meetcode.battle", name = {"enabled", "realtime-enabled"}, havingValue = "true")
public @interface BattleRealtimeEnabled {}
