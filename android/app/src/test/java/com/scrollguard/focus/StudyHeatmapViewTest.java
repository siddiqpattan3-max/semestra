package com.scrollguard.focus;

import org.junit.Test;
import static org.junit.Assert.*;

public class StudyHeatmapViewTest {
    @Test
    public void intensityLevel_scalesWithDailyGoal() {
        assertEquals(0, StudyHeatmapView.intensityLevel(0, 180));
        assertEquals(1, StudyHeatmapView.intensityLevel(15, 180));
        assertEquals(2, StudyHeatmapView.intensityLevel(60, 180));
        assertEquals(3, StudyHeatmapView.intensityLevel(120, 180));
        assertEquals(4, StudyHeatmapView.intensityLevel(180, 180));
        assertEquals(4, StudyHeatmapView.intensityLevel(240, 180));
    }
}
