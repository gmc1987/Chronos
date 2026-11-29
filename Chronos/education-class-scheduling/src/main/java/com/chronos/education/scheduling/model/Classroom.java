package com.chronos.education.scheduling.model;

import com.chronos.model.pojo.BaseEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(
		name = "edu_classroom",
		uniqueConstraints = @UniqueConstraint(name = "uk_edu_classroom_code", columnNames = "room_code"))
public class Classroom extends BaseEntity {
	@Column(name = "room_code", length = 64, nullable = false)
	private String roomCode;

	@Column(name = "room_name", length = 128, nullable = false)
	private String roomName;

	@Column(name = "campus_id", length = 64)
	private String campusId;

	@Column(name = "building_name", length = 128)
	private String buildingName;

	@Column(name = "floor_id", length = 64)
	private String floorId;

	@Column(name = "room_number", length = 64)
	private String roomNumber;

	@Column(name = "capacity", nullable = false)
	private Integer capacity = 0;

	@Column(name = "room_type", length = 32, nullable = false)
	private String roomType = "STANDARD";

	@Column(name = "equipment_codes", length = 1000)
	private String equipmentCodes;

	@Column(name = "enabled", nullable = false)
	private Boolean enabled = true;

	@Column(name = "scheduling_enabled", nullable = false)
	private Boolean schedulingEnabled;

	@Column(name = "exam_enabled", nullable = false)
	private Boolean examEnabled;

	public boolean allowsScheduling() {
		return Boolean.TRUE.equals(enabled) && Boolean.TRUE.equals(schedulingEnabled);
	}

	public boolean allowsExams() {
		return Boolean.TRUE.equals(enabled) && Boolean.TRUE.equals(examEnabled);
	}

	public static boolean defaultsToTeaching(String type) {
		return java.util.Set.of("STANDARD", "LAB", "COMPUTER", "SPECIAL").contains(type);
	}
}
