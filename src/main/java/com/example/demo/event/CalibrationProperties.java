package com.example.demo.event;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

// 확률 보정값: application.properties의 calibration.* 값을 읽어 옴
@Component
@ConfigurationProperties(prefix = "calibration")
public class CalibrationProperties {

    private double birthK = 1.0;               // 출산 보정 배율 (미혼·낳지 않기 비율 보정)
    private int avgMarryAge = 30;              // 평균 결혼 나이
    private double unemploymentK = 0.4;        // 실업률 → 1년 실직 확률 배율
    private double migrationMin = 0.5;         // 이민 배율 하한
    private double migrationMax = 2.0;         // 이민 배율 상한
    private double baseLifeExpectancy = 75;    // 나라 건강 배율 기준 기대수명
    private double healthMin = 0.8;            // 나라 건강 배율 하한
    private double healthMax = 2.0;            // 나라 건강 배율 상한
    private double crimeFemale = 0.08;         // 위험한 제안 여성 배율

    public double getBirthK() { return birthK; }
    public void setBirthK(double birthK) { this.birthK = birthK; }
    public int getAvgMarryAge() { return avgMarryAge; }
    public void setAvgMarryAge(int avgMarryAge) { this.avgMarryAge = avgMarryAge; }
    public double getUnemploymentK() { return unemploymentK; }
    public void setUnemploymentK(double unemploymentK) { this.unemploymentK = unemploymentK; }
    public double getMigrationMin() { return migrationMin; }
    public void setMigrationMin(double migrationMin) { this.migrationMin = migrationMin; }
    public double getMigrationMax() { return migrationMax; }
    public void setMigrationMax(double migrationMax) { this.migrationMax = migrationMax; }
    public double getBaseLifeExpectancy() { return baseLifeExpectancy; }
    public void setBaseLifeExpectancy(double baseLifeExpectancy) { this.baseLifeExpectancy = baseLifeExpectancy; }
    public double getHealthMin() { return healthMin; }
    public void setHealthMin(double healthMin) { this.healthMin = healthMin; }
    public double getHealthMax() { return healthMax; }
    public void setHealthMax(double healthMax) { this.healthMax = healthMax; }
    public double getCrimeFemale() { return crimeFemale; }
    public void setCrimeFemale(double crimeFemale) { this.crimeFemale = crimeFemale; }
}