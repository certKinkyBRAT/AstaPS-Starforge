package emu.grasscutter.game.combine;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.google.gson.Gson;
import emu.grasscutter.data.excels.CombineData;
import org.junit.jupiter.api.Test;

class UpgradeQuoteTest {
    @Test
    void upgradesKeepNativeMaterialCountsAndTheAdjustedMoraFee() {
        for (int category : new int[]{120000, 130000, 140000, 150000}) {
            for (int nativeCount : new int[]{3, 5}) {
                var data = new Gson().fromJson("""
                        {"subCombineType":%d,"resultItemCount":1,"scoinCost":125,
                         "materialItems":[{"id":112001,"count":%d},{}]}
                        """.formatted(category, nativeCount), CombineData.class);
                data.onLoad();
                assertEquals(1, data.getMaterialItems().size());
                assertEquals(nativeCount, data.getMaterialItems().getFirst().getCount());
                assertEquals(625, data.getScoinCost());
            }
        }
    }
}
