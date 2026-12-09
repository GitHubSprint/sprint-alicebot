package org.alicebot.ab;
import java.io.BufferedWriter;
import java.io.FileWriter;
import java.util.*;

import org.alicebot.ab.llm.ChatAttachment;
import org.alicebot.ab.llm.ChatContext;
import org.alicebot.ab.llm.LlmProviderConfig;
import org.alicebot.ab.model.block.AliceBotLlmModelMapper;
import org.alicebot.ab.model.block.Block;
import org.alicebot.ab.model.block.LlmType;
import org.alicebot.ab.model.block.Node;
import org.alicebot.ab.utils.AlicebotContextProvider;
import org.alicebot.ab.utils.IOUtils;
import org.alicebot.ab.utils.SprintUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
/* Program AB Reference AIML 2.0 implementation
        Copyright (C) 2013 ALICE A.I. Foundation
        Contact: info@alicebot.org

        This library is free software; you can redistribute it and/or
        modify it under the terms of the GNU Library General Public
        License as published by the Free Software Foundation; either
        version 2 of the License, or (at your option) any later version.

        This library is distributed in the hope that it will be useful,
        but WITHOUT ANY WARRANTY; without even the implied warranty of
        MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU
        Library General Public License for more details.

        You should have received a copy of the GNU Library General Public
        License along with this library; if not, write to the
        Free Software Foundation, Inc., 51 Franklin St, Fifth Floor,
        Boston, MA  02110-1301, USA.
*/
/**
 * Class encapsulating a chat session between a bot and a client
 */
public class Chat {
    private static final Logger log = LoggerFactory.getLogger(Chat.class);        
    private final Date sessionCreated;    
    
    public Bot bot;
    public String sessionId = MagicStrings.unknown_session_id;
    public History<History> thatHistory= new History<>("that");
    public History<String> requestHistory= new History<>("request");
    public History<String> responseHistory= new History<>("response");
    public History<String> inputHistory= new History<>("input");
    public Predicates predicates = new Predicates();
    public static String matchTrace = "";
    public static boolean locationKnown = false;
    public static String longitude;
    public static String latitude;

    public String currentQuestion;

    public String lastResponse;
    public int maxHistory = 0;
    public String channel;
    public Map<String, ChatContext> llmContext = new HashMap<>();
    public final List<ChatAttachment> pendingAttachments = new ArrayList<>();
    public String symbol;

    public void setPendingAttachments(List<ChatAttachment> attachments) {
        pendingAttachments.clear();
        if (attachments != null && !attachments.isEmpty()) {
            pendingAttachments.addAll(attachments);
        }
    }

    public void clearPendingAttachments() {
        pendingAttachments.clear();
    }

    /**
     * Constructor  (defualt customer ID)
     *
     * @param bot    the bot to chat with
     */
    public Chat(Bot bot)  {
        this(bot, UUID.randomUUID().toString(), "CHAT", "sprint");
    }

    /**
     * Constructor
     * @param bot             bot to chat with
     * @param sessionId      unique session id      
     */
    public Chat(Bot bot, String sessionId, String channel, String symbol) {
        this.sessionId = sessionId;
        this.bot = bot;
        this.sessionCreated = Calendar.getInstance().getTime();
        this.channel = channel;
        this.symbol = symbol;

        History<String> contextThatHistory = new History<>();
        contextThatHistory.add(MagicStrings.default_that);
        thatHistory.add(contextThatHistory);
        addPredicates();
        predicates.put("topic", MagicStrings.default_topic);

        Block block = SprintUtils.getBlock(bot.name);

        if(block != null && !block.nodes().isEmpty()) {
            AlicebotContextProvider provider = AlicebotContext.getProvider();
            if (provider == null) {
                log.warn("{} AlicebotContextProvider is not initialized. Skipping block LLM initialization.", sessionId);
            } else {
                Map<LlmType, LlmProviderConfig> providerConfigCache = new EnumMap<>(LlmType.class);
                for(Node node : block.nodes()) {
                    log.info("Chat Node: {}", node.name());
                    try {
                        final String finalModel = node.model();

                        AliceBotLlmModelMapper mappedModel = provider.getLlmModelMapper(finalModel, symbol);

                        if(mappedModel == null) {
                            log.warn("No model mapping found for model '{}'. Continue", finalModel);
                            continue;
                        }

                        int iMaxResponse = maxHistory;
                        if(iMaxResponse == 0) {
                            LlmProviderConfig providerConfig = providerConfigCache.computeIfAbsent(
                                    mappedModel.getLlmType(),
                                    type -> provider.getLlmProviderConfig(type, bot.name, symbol)
                            );
                            if (providerConfig != null) {
                                iMaxResponse = providerConfig.maxHistory();
                            }
                        }

                        ChatContext nodeContext = new ChatContext();
                        nodeContext.setMaxHistory(iMaxResponse);
                        nodeContext.setSystemPrompt(node.system());
                        nodeContext.addAssistantMessage(node.assistant());
                        nodeContext.setAddParams(node.addparams());
                        nodeContext.setModel(mappedModel.getModelName());

                        log.info("{} Chat model: {} node {} response: \n{}", sessionId, mappedModel.getLlmType().name(), node.name(), nodeContext);
                        llmContext.put(node.name(), nodeContext);

                    } catch (Exception e) {
                        log.error("Chat error",e);
                    }
                }
            }
        }
    }



    public Date getSessionCreated() 
    {
        return sessionCreated;
    }
    
    public String getBotName() {
        return bot.name;
    }

    public String getTtsName() {
        return bot.properties.get("tts_name");
    }

    public String getAsrName() {
        return bot.properties.get("asr_name");
    }

    public String getConfidenceLevel() {
        return bot.properties.get("confidence_level");
    }

    public String getAttachments() {
        return bot.properties.get("attachments");
    }
       
    /**
     * Load all predicate defaults
     */
    void addPredicates() {
        try {
            predicates.getPredicateDefaults(MagicStrings.config_path+"/predicates.txt") ;
        } catch (Exception ex)  {
            log.error("addPredicates Error", ex);
        }
    }

    /**
     * Chat session terminal interaction
     */
    public void chat () {
        BufferedWriter bw = null;
        String logFile = MagicStrings.log_path+"/log_"+sessionId+".txt";
        try {
            //Construct the bw object
            bw = new BufferedWriter(new FileWriter(logFile, true)) ;
            String request="SET PREDICATES";
            String response = multisentenceRespond(request);
            while (!request.equals("quit")) {
                System.out.print("Human: ");
				request = IOUtils.readInputTextLine();
                response = multisentenceRespond(request);
                log.info(sessionId + " chat Robot: "+response);
                bw.write("Human: "+request);
                bw.newLine();
                bw.write("Robot: "+response);
                bw.newLine();
                bw.flush();
            }
            bw.close();
        } catch (Exception ex) {
            log.error("chat Error", ex);
        }
    }

    /**
     * Return bot response to a single sentence input given conversation context
     *
     * @param input         client input
     * @param that          bot's last sentence
     * @param topic         current topic
     * @param contextThatHistory         history of "that" values for this request/response interaction
     * @return              bot's reply
     */
    String respond(String input, String that, String topic, History contextThatHistory) {
        String response;
        inputHistory.add(input);
        response = AIMLProcessor.respond(input, that, topic, this);
        String normResponse = bot.preProcessor.normalize(response);

        String sentences[] = bot.preProcessor.sentenceSplit(normResponse);
        for (String sentence : sentences) {
            that = sentence;
            if (that.trim().isEmpty()) that = MagicStrings.default_that;
            contextThatHistory.add(that);
        }
        return response.trim()+"  ";
    }

    /**
     * Return bot response given an input and a history of "that" for the current conversational interaction
     *
     * @param input       client input
     * @param contextThatHistory  history of "that" values for this request/response interaction
     * @return    bot's reply
     */
    String respond(String input, History<String> contextThatHistory) {
        History hist = thatHistory.get(0);
        String that;
        if (hist == null) that = MagicStrings.default_that;
        else that = hist.getString(0);
        return respond(input, that, predicates.get("topic"), contextThatHistory);
    }
    public String multisentenceRespond(String request, String lastResponse) {
        this.lastResponse = lastResponse;
        return multisentenceRespond(request);
    }

    public void resetClassCache() {
        SprintUtils.resetClassCache();
    }

    /**
     * return a compound response to a multiple-sentence request. "Multiple" means one or more.
     *
     * @param text      client's multiple-sentence input
     * @return    bot's compound response
     */
    private static String removePunctuation(String text) {
        return text
                .replaceAll("[?!.]", "")
                .replaceAll("[\\s]+", " ")
                .trim();
    }
    public String multisentenceRespond(String request) {
        StringBuilder response= new StringBuilder();
        matchTrace="";
        try {

            String configLocale = Objects.equals(bot.properties.get("max_input_length"), MagicStrings.unknown_property_value) ?
                    null : bot.properties.get("max_input_length");

            Boolean disableSentenceSplitting = !Objects.equals(bot.properties.get("disable_sentence_splitting"), MagicStrings.unknown_property_value)
                    && Boolean.parseBoolean(bot.properties.get("disable_sentence_splitting"));

            log.info("multisentenceRespond max_input_length: {} disable_sentence_splitting: {}", configLocale, disableSentenceSplitting);

            if(disableSentenceSplitting) {
                request = removePunctuation(request);
            }

            int maskInputLength = 0;
            if (configLocale != null) {
                 maskInputLength = Integer.parseInt(configLocale);
            }
            if (maskInputLength > 0 && request.length() > maskInputLength) {
                request = request.substring(0, maskInputLength);
                log.warn("multisentenceRespond Request length {} exceeds max_input_length {}. Truncating request. New request: {}",
                        request.length(), maskInputLength, request);
            }

            String norm = bot.preProcessor.normalize(request);

            log.info("{} multisentenceRespond request = {} normalized = {}", sessionId, request, norm);

            String[] sentences = bot.preProcessor.sentenceSplit(norm);
            History<String> contextThatHistory = new History<>("contextThat");
            for (String sentence : sentences) {
                log.info("{} Human: {}", sessionId, sentence);
                currentQuestion = sentence.toLowerCase();
                AIMLProcessor.trace_count = 0;
                String reply = respond(sentence, contextThatHistory);
                response.append("  ").append(reply);
                log.info("{} Robot: {}", sessionId, reply);
            }
            requestHistory.add(request);
            responseHistory.add(response.toString());
            thatHistory.add(contextThatHistory);
        } catch (Exception ex) {
            log.error("multisentenceRespond Error", ex);
            return MagicStrings.error_bot_response();
        }

        bot.writeLearnfIFCategories();
        return response.toString().trim();
    }


    public static void setMatchTrace(String newMatchTrace) {
		matchTrace = newMatchTrace;
	}


    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Chat chat)) return false;

        if (!getSessionCreated().equals(chat.getSessionCreated())) return false;
        return sessionId.equals(chat.sessionId);
    }

    @Override
    public int hashCode() {
        int result = getSessionCreated().hashCode();
        result = 31 * result + sessionId.hashCode();
        return result;
    }
}
