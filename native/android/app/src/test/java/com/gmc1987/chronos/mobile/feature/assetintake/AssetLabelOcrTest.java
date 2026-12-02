package com.gmc1987.chronos.mobile.feature.assetintake;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class AssetLabelOcrTest {
    @Test public void readsLatinSerialAndAdjacentModel() {
        AssetLabelOcr.Result result = AssetLabelOcr.parse("S/N: Ab0123-9  Model No.: M456");
        assertEquals("Ab0123-9", result.serialNumber);
        assertEquals("M456", result.modelName);
    }

    @Test public void readsChineseLabelAndValueOnNextLine() {
        AssetLabelOcr.Result result = AssetLabelOcr.parse("序列号：\n000123\n规格：220 V / 50 Hz");
        assertEquals("000123", result.serialNumber);
        assertEquals("220 V / 50 Hz", result.specification);
    }

    @Test public void doesNotUseModelAsSerialNumber() {
        assertEquals("", AssetLabelOcr.parse("Model: SN123456").serialNumber);
        assertEquals("", AssetLabelOcr.parse("S/N:\nModel: ABC123456").serialNumber);
    }
}
