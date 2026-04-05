package com.arclearn.calendarhelper.core.domain.user.entity;

import com.arclearn.calendarhelper.core.domain.schedule.vo.ConstraintId;
import com.arclearn.calendarhelper.core.domain.user.vo.UserId;
import com.arclearn.calendarhelper.core.domain.user.vo.UserName;
import com.arclearn.calendarhelper.core.domain.habit.vo.HabitId;
import com.arclearn.calendarhelper.core.domain.user.vo.UserPreferences;

import java.util.List;

/**
 * 用户聚合：封装用户核心身份、行为能力以及关联资源的边界，是系统中用户领域的根聚合
 *
 * 聚合职责：
 * 1.管理用户身份标识 UserId、基础信息 UserName 以及个性化配置 UserPreferences
 * 2.处理用户输入交互，识别习惯模式并维护习惯/约束的关联关系
 * 3.提供日程冲突检测、个性化时间建议等核心业务能力
 * 4.与记忆系统协作完成用户行为记忆与模式的提取
 *
 * 聚合根：
 * {@link User} 所有对聚合内元素的操作必须通过聚合根发起
 *
 * 包含元素：
 * 值对象：{@link UserId}、{@link UserName}、{@link UserPreferences}
 * 关联引用：{@link HabitId}、{@link ConstraintId}
 *
 * 核心业务规则：
 * 1.用户习惯模式识别需要基于历史交互记录（通过{@link #recordInteraction(Interaction)积累}）；
 * 2.日程冲突检测需要结合自己已关联的约束（constraintIds）和习惯（habitIds）；
 * 3.个性化时间建议需要匹配用户偏好（UserPreferences）中的工作时段等配置。
 *
 * 边界约束：
 * 禁止直接修改habitIds/constraintIds，只能通过聚合根的业务方法（如detectHabitPattern）间接删除；
 * 用户输入处理必须携带SessionContext，确保上下文的完整性；
 * MemorySystem仅能由所属User聚合根触发交互处理（processInteraction）。
 *
 * 核心操作：
 * {@link #handleInput(String, SessionContext)}：统一处理用户输入，返回响应结果；
 * {@link #detectHabitPattern(Interaction)}：基于交互识别用户习惯模式；
 * {@link #checkSecheduleConflict(ProposedSchedule)}：检测拟提案日程的冲突；
 * {@link #recordInteraction(Interaction)}：记录用户交互，供记忆系统分析；
 *
 * @see Habit
 * @see Constraint
 */
public class User {
    private UserId id;
    private UserName name;
    private UserPreferences preferences;
    private List<HabitId> habitIds;
    private List<ConstraintId> constraintIds;
}
