package kensei.points.bot;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.bots.DefaultBotOptions;
import org.telegram.telegrambots.bots.TelegramLongPollingBot;
import org.telegram.telegrambots.meta.api.methods.AnswerCallbackQuery;
import org.telegram.telegrambots.meta.api.methods.AnswerInlineQuery;
import org.telegram.telegrambots.meta.api.methods.GetFile;
import org.telegram.telegrambots.meta.api.methods.GetMe;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.methods.updatingmessages.*;
import org.telegram.telegrambots.meta.api.objects.*;
import org.telegram.telegrambots.meta.api.objects.inlinequery.InlineQuery;
import org.telegram.telegrambots.meta.api.objects.inlinequery.inputmessagecontent.InputTextMessageContent;
import org.telegram.telegrambots.meta.api.objects.inlinequery.result.*;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.*;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.*;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;
import org.telegram.telegrambots.meta.exceptions.TelegramApiRequestException;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.*;

@Component
@Slf4j
public class BotController extends TelegramLongPollingBot {
    private static final String RESULTS = "Вивести результати";
    private static final String RESULTS_OK = "results_ok";
    private static final String IMPORT = "Завантажити спортсменів";
    private static final int FILE_LIMIT = 1024 * 1024;
    private final Map<Long, Bout> bouts = new HashMap<>();
    private final BotService service;
    private final BotConfig config;
    private User botIdentity;

    public BotController(BotConfig config, BotService service) {
        super(pollingOptions(), config.getToken());
        this.config = config;
        this.service = service;
    }

    private static DefaultBotOptions pollingOptions() {
        var options = new DefaultBotOptions();
        options.setAllowedUpdates(List.of("message", "inline_query", "callback_query"));
        return options;
    }

    void loadIdentity() throws TelegramApiException {
        botIdentity = execute(new GetMe());
        if (!Boolean.TRUE.equals(botIdentity.getSupportInlineQueries())) {
            log.warn("Inline-пошук для @{} вимкнено в Telegram", getBotUsername());
        }
    }

    @Override public String getBotUsername() { return botIdentity.getUserName(); }

    @Override public synchronized void onUpdateReceived(Update update) {
        Long chat = null;
        try {
            if (update.hasInlineQuery()) {
                search(update.getInlineQuery());
            } else if (update.hasCallbackQuery()) {
                var callback = update.getCallbackQuery();
                chat = callback.getFrom().getId();
                callback(chat, callback);
            } else if (update.hasMessage() && update.getMessage().isUserMessage()) {
                var message = update.getMessage();
                chat = message.getChatId();
                handleMessage(chat, message);
            }
        } catch (Exception ex) {
            log.error("Помилка обробки оновлення {}", update.getUpdateId(), ex);
            if (chat != null) {
                try { send(chat, "Не вдалося виконати дію. Натисніть /start, щоб повернутися до бою.", null); }
                catch (TelegramApiException ignored) { log.warn("Не вдалося повідомити суддю"); }
            }
        }
    }

    private void handleMessage(long chat, Message message) throws TelegramApiException, IOException {
        var bout = bouts.computeIfAbsent(chat, key -> new Bout());
        var text = message.getText();
        if (RESULTS.equals(text)) {
            var chunks = service.results();
            for (var chunk : chunks.subList(0, chunks.size() - 1)) send(chat, chunk, null);
            send(chat, chunks.getLast(), keyboard(List.of(List.of(button("ОК", RESULTS_OK)))));
        } else if (IMPORT.equals(text) && Objects.equals(chat, config.getCreatorId())) {
            bout.importing = true;
            send(chat, "Надішліть .txt у UTF-8, один ПІБ на рядок (до 1 МіБ).", null);
        } else if (message.hasDocument() && bout.importing) {
            importFile(chat, message.getDocument(), bout);
        } else if (message.getViaBot() != null && botIdentity.getId().equals(message.getViaBot().getId())
                && text != null && text.startsWith("Вибір ")) {
            var parts = text.split(" ", 5);
            if (parts.length >= 4) choose(chat, bout, parts[1], parts[2], parts[3], message.getMessageId());
        } else if (text != null && !text.isBlank() && !text.startsWith("/") && bout.athletes[1] == null) {
            String prefix = text.strip();
            String mention = "@" + getBotUsername();
            if (prefix.regionMatches(true, 0, mention, 0, mention.length())
                    && (prefix.length() == mention.length() || Character.isWhitespace(prefix.charAt(mention.length())))) {
                prefix = prefix.substring(mention.length()).stripLeading();
            }
            showMatches(chat, bout, prefix);
        } else {
            bout.importing = false;
            var results = new KeyboardRow();
            results.add(RESULTS);
            var markup = ReplyKeyboardMarkup.builder().keyboardRow(results).resizeKeyboard(true);
            if (Objects.equals(chat, config.getCreatorId())) {
                var upload = new KeyboardRow();
                upload.add(IMPORT);
                markup.keyboardRow(upload);
            }
            send(chat, "Kensei Points", markup.build());
            resume(chat, bout);
        }
    }

    private void showMatches(long chat, Bout bout, String prefix) throws TelegramApiException {
        int side = bout.athletes[0] == null ? 0 : 1;
        var rows = new ArrayList<List<InlineKeyboardButton>>();
        for (var athlete : service.search(prefix, 0)) {
            if (side == 1 && athlete.getId().equals(bout.athletes[0].getId())) continue;
            if (rows.size() == 10) {
                send(chat, "Знайдено понад 10 спортсменів. Введіть більше літер.", null);
                return;
            }
            String action = "pick:" + bout.token + ":" + side + ":" + athlete.getId();
            rows.add(List.of(button(athlete.getFullName(), action)));
        }
        if (rows.isEmpty()) send(chat, "Збігів немає. Спробуйте інший початок ПІБ.", null);
        else send(chat, "Оберіть спортсмена для " + (side == 0 ? "АКА" : "АО"), keyboard(rows));
    }

    private void choose(long chat, Bout bout, String token, String selectedSide, String id, int messageId)
            throws TelegramApiException {
        int side = bout.athletes[0] == null ? 0 : 1;
        if (!bout.token.equals(token) || !Integer.toString(side).equals(selectedSide) || bout.athletes[1] != null) return;
        var chosen = service.participant(Integer.parseInt(id)).orElse(null);
        if (chosen == null || (side == 1 && chosen.getId().equals(bout.athletes[0].getId()))) return;
        bout.athletes[side] = chosen;
        remove(chat, messageId);
        resume(chat, bout);
    }

    private void importFile(long chat, Document doc, Bout bout) throws IOException, TelegramApiException {
        if (doc.getFileName() == null || !doc.getFileName().toLowerCase(Locale.ROOT).endsWith(".txt")
                || doc.getFileSize() == null || doc.getFileSize() > FILE_LIMIT) {
            send(chat, "Потрібен файл .txt до 1 МіБ.", null);
            return;
        }
        var file = execute(new GetFile(doc.getFileId()));
        try (var stream = downloadFileAsStream(file)) {
            var bytes = stream.readNBytes(FILE_LIMIT + 1);
            if (bytes.length > FILE_LIMIT) throw new IllegalArgumentException("Файл перевищує 1 МіБ.");
            var content = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
            int added = service.importRoster(content);
            bout.importing = false;
            send(chat, "Додано спортсменів: " + added, null);
        } catch (java.nio.charset.CharacterCodingException ex) {
            send(chat, "Збережіть файл у UTF-8 і надішліть ще раз.", null);
        } catch (IllegalArgumentException ex) {
            send(chat, ex.getMessage(), null);
        }
    }


    private void search(InlineQuery query) throws TelegramApiException {
        var bout = bouts.computeIfAbsent(query.getFrom().getId(), key -> new Bout());
        var results = new ArrayList<InlineQueryResult>();
        String next = "";
        if (bout.athletes[1] == null) {
            int side = bout.athletes[0] == null ? 0 : 1;
            int page = (query.getOffset() == null || query.getOffset().isEmpty()) ? 0 : Integer.parseInt(query.getOffset());
            var matches = service.search(query.getQuery().strip(), page);
            for (var p : matches) {
                if (side == 1 && p.getId().equals(bout.athletes[0].getId())) continue;
                String selection = "Вибір " + bout.token + " " + side + " " + p.getId() + " " + p.getFullName();
                results.add(InlineQueryResultArticle.builder().id(p.getId().toString()).title(p.getFullName())
                        .inputMessageContent(new InputTextMessageContent(selection)).build());
            }
            if (matches.size() == 50) next = Integer.toString(page + 1);
        }
        log.debug("Inline query {}: {} results", query.getId(), results.size());
        execute(AnswerInlineQuery.builder().inlineQueryId(query.getId()).results(results)
                .isPersonal(true).cacheTime(0).nextOffset(next).build());
    }

    private void resume(long chat, Bout bout) throws TelegramApiException {
        Integer previousMessage = bout.selectionPrompt;
        if (bout.athletes[1] == null) {
            String side = bout.athletes[0] == null ? "АКА" : "АО";
            var pick = InlineKeyboardButton.builder().text("Обрати " + side).switchInlineQueryCurrentChat("").build();
            String selected = bout.athletes[0] == null ? "" : "АКА: " + bout.athletes[0].getFullName() + "\n";
            String prompt = selected + "Введіть ПІБ " + side + ":\nНатисніть «Обрати " + side
                    + "» і введіть прізвище після імені бота. Або надішліть початок прізвища в чат.";
            bout.selectionPrompt = send(chat, prompt, keyboard(List.of(List.of(pick)))).getMessageId();
        } else if (bout.confirmation != null) {
            previousMessage = bout.confirmation;
            confirm(chat, bout);
        } else {
            if (bout.menu != null) previousMessage = bout.menu;
            bout.menu = send(chat, scoreboard(bout), controls()).getMessageId();
            bout.selectionPrompt = null;
        }
        if (previousMessage != null) remove(chat, previousMessage);
    }

    private String scoreboard(Bout bout) {
        return "🔴 АКА · " + bout.score(0) + " — " + bout.athletes[0].getFullName()
                + "\n🔵 АО · " + bout.score(1) + " — " + bout.athletes[1].getFullName();
    }

    private InlineKeyboardMarkup controls() {
        var rows = new ArrayList<List<InlineKeyboardButton>>();
        for (String sign : List.of("+", "-")) {
            for (var award : Bout.Award.values()) {
                String label = sign.equals("-") ? "-" + award : award.name();
                rows.add(List.of(button("🔴 " + label, "0" + sign + award), button("🔵 " + label, "1" + sign + award)));
            }
        }
        rows.add(List.of(button("Скасувати бій", "cancel")));
        rows.add(List.of(button("Завершити бій", "finish")));
        return keyboard(rows);
    }

    private void callback(long chat, CallbackQuery query) throws TelegramApiException {
        execute(AnswerCallbackQuery.builder().callbackQueryId(query.getId()).build());
        if (query.getMessage() == null || query.getMessage().getChatId() != chat) return;
        int id = query.getMessage().getMessageId();
        String action = query.getData();
        if (RESULTS_OK.equals(action)) {
            resume(chat, bouts.computeIfAbsent(chat, key -> new Bout()));
            execute(EditMessageReplyMarkup.builder().chatId(chat).messageId(id).build());
            return;
        }
        var bout = bouts.get(chat);
        if (bout == null) return;
        if (action.startsWith("pick:")) {
            var parts = action.split(":");
            if (parts.length == 4) choose(chat, bout, parts[1], parts[2], parts[3], id);
            return;
        }
        if (bout.confirmation != null) {
            if (id != bout.confirmation) return;
            if (action.equals("back")) {
                bout.confirmation = null;
                remove(chat, id);
            } else if (action.equals("ok")) {
                service.finish(bout.athletes[0].getId(), bout.score(0), bout.athletes[1].getId(), bout.score(1));
                restart(chat, bout);
            }
        } else if (Objects.equals(bout.menu, id)) {
            if (action.equals("finish")) confirm(chat, bout);
            else if (action.equals("cancel")) restart(chat, bout);
            else if (action.matches("[01][+-](IPPON|WAZARI|YUKO)")) {
                int side = action.charAt(0) - '0';
                var award = Bout.Award.valueOf(action.substring(2));
                int change = action.charAt(1) == '+' ? 1 : -1;
                int before = bout.score(side);
                bout.adjust(side, award, change);
                if (before == bout.score(side)) return;
                try {
                    execute(EditMessageText.builder().chatId(chat).messageId(id)
                            .text(scoreboard(bout)).replyMarkup(controls()).build());
                } catch (TelegramApiException ex) {
                    // Telegram may have applied the edit before the original response was lost.
                    if (ex instanceof TelegramApiRequestException request
                            && request.getApiResponse() != null
                            && request.getApiResponse().startsWith("Bad Request: message is not modified")) return;
                    bout.adjust(side, award, -change);
                    throw ex;
                }
            }
        }
    }

    private void confirm(long chat, Bout bout) throws TelegramApiException {
        bout.confirmation = send(chat, "Завершити бій і зарахувати бали?\n\n" + scoreboard(bout),
                keyboard(List.of(List.of(button("Скасувати", "back"), button("ОК", "ok"))))).getMessageId();
    }

    private void restart(long chat, Bout old) throws TelegramApiException {
        var fresh = new Bout();
        bouts.put(chat, fresh);
        remove(chat, old.menu);
        if (old.confirmation != null) remove(chat, old.confirmation);
        resume(chat, fresh);
    }

    private void remove(long chat, int message) {
        try { execute(DeleteMessage.builder().chatId(chat).messageId(message).build()); }
        catch (TelegramApiException ex) { log.warn("Не вдалося видалити повідомлення {}", message); }
    }

    private Message send(long chat, String text, ReplyKeyboard markup) throws TelegramApiException {
        return execute(SendMessage.builder().chatId(chat).text(text).replyMarkup(markup).build());
    }

    private InlineKeyboardButton button(String text, String data) {
        return InlineKeyboardButton.builder().text(text).callbackData(data).build();
    }

    private InlineKeyboardMarkup keyboard(List<List<InlineKeyboardButton>> rows) {
        return InlineKeyboardMarkup.builder().keyboard(rows).build();
    }
}
