package org.alicebot.ab.utils;

import org.alicebot.ab.llm.LlmProviderConfig;
import org.alicebot.ab.model.Param;
import org.alicebot.ab.model.PythonPluginConfig;
import org.alicebot.ab.model.Report;
import org.alicebot.ab.model.block.AliceBotLlmModelMapper;
import org.alicebot.ab.model.block.LlmType;

import java.util.List;
import java.util.Map;
import java.util.Set;

public interface AlicebotContextProvider {
    Map<String, String> getSessionData(String sessionId);
    void updateSessionData(String sessionId, Map<String, String> data);
    String getDbSelect(String reportName, Set<Param> params);
    void reportSave(String name, String symbol, Report report, String sessionId);
    String getRecordStatus(String parameter);
    String getRecord(String parameter);
    String updateRecord(String parameter);
    String updateRecordStatus(String parameter);
    Long getRecordId(String campaignName, String phoneNum);
    List<String> getcampaigns(String phoneNum, boolean active);

    LlmProviderConfig getLlmProviderConfig(LlmType llmType, String botName, String symbol);
    AliceBotLlmModelMapper getLlmModelMapper(String modelLabel, String symbol);
    PythonPluginConfig getPythonPluginConfig();

    default String extractDocumentText(byte[] data, String fileName, String mimeType) {
        return null;
    }
}
