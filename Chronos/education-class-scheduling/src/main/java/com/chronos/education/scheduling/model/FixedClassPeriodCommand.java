package com.chronos.education.scheduling.model;

import java.util.List;

/** Same weekly period for one or more administrative classes, without reserving a room. */
public record FixedClassPeriodCommand(String semesterCode, String courseId, List<String> classIds,
		Integer dayOfWeek, Integer periodNo, Integer startWeek, Integer endWeek, boolean allClasses) {
}
