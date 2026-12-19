package kensei.points.bot;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.telegram.telegrambots.meta.api.methods.*;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.methods.updatingmessages.*;
import org.telegram.telegrambots.meta.api.objects.*;
import org.telegram.telegrambots.meta.api.objects.inlinequery.InlineQuery;
import org.telegram.telegrambots.meta.api.objects.inlinequery.inputmessagecontent.InputTextMessageContent;
import org.telegram.telegrambots.meta.api.objects.inlinequery.result.InlineQueryResultArticle;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.*;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class BotControllerTest {
    private final BotService service = mock(BotService.class);
    private final List<BotApiMethod<?>> requests = new ArrayList<>();
    private final User judge = new User(1234L, "Суддя", false);
    private final User identity = new User(5678L, "Kensei", true);
    private BotController bot;
    private int lastSentId;

    @BeforeEach
    void setUp() throws Exception {
        var config = new BotConfig();
        config.setToken("local-only");
        config.setCreatorId(judge.getId());
        identity.setUserName("local_test_bot");
        identity.setSupportInlineQueries(true);
        bot = spy(new BotController(config, service));
        doAnswer(invocation -> {
            BotApiMethod<?> request = invocation.getArgument(0);
            request.validate();
            requests.add(request);
            if (request instanceof GetMe) return identity;
            if (request instanceof SendMessage) return message(++lastSentId);
            return true;
        }).when(bot).execute(org.mockito.ArgumentMatchers.<BotApiMethod<java.io.Serializable>>any());
        bot.loadIdentity();
    }

    private Message message(int id) {
        var message = new Message();
        message.setChat(new Chat(judge.getId(), "private"));
        message.setMessageId(id);
        return message;
    }

    private void send(String text, User via) {
        var message = message(777);
        message.setText(text);
        message.setViaBot(via);
        var update = new Update();
        update.setMessage(message);
        bot.onUpdateReceived(update);
    }

    private <T> T last(Class<T> type) {
        return requests.stream().filter(type::isInstance).map(type::cast).toList().getLast();
    }

    private void click(int id, String data) {
        var callback = new CallbackQuery();
        callback.setMessage(message(id));
        callback.setId("query-" + requests.size());
        callback.setFrom(judge);
        callback.setData(data);
        var update = new Update();
        update.setCallbackQuery(callback);
        bot.onUpdateReceived(update);
        assertEquals(callback.getId(), last(AnswerCallbackQuery.class).getCallbackQueryId());
    }

    private InlineKeyboardMarkup buttons() {
        return (InlineKeyboardMarkup) last(SendMessage.class).getReplyMarkup();
    }

    private ParticipantEntity athlete(int id, String name) {
        var participant = new ParticipantEntity();
        participant.setFullName(name);
        participant.setId(id);
        when(service.participant(id)).thenReturn(Optional.of(participant));
        return participant;
    }

    private int selectOpponents() {
        var aka = athlete(1, "Петренко Петро");
        var ao = athlete(2, "Іваненко Іван");
        send("/start", null);
        var main = (ReplyKeyboardMarkup) requests.stream().filter(SendMessage.class::isInstance)
                .map(SendMessage.class::cast).findFirst().orElseThrow().getReplyMarkup();
        assertEquals(List.of("Вивести результати", "Завантажити спортсменів"),
                main.getKeyboard().stream().map(row -> row.getFirst().getText()).toList());
        assertEquals("", buttons().getKeyboard().getFirst().getFirst().getSwitchInlineQueryCurrentChat());
        var query = new InlineQuery();
        query.setId("inline");
        query.setQuery("Пет");
        query.setFrom(judge);
        when(service.search("Пет", 0)).thenReturn(List.of(aka));
        var update = new Update();
        update.setInlineQuery(query);
        bot.onUpdateReceived(update);
        var article = (InlineQueryResultArticle) last(AnswerInlineQuery.class).getResults().getFirst();
        assertEquals(aka.getFullName(), article.getTitle());
        send(((InputTextMessageContent) article.getInputMessageContent()).getMessageText(), identity);
        assertTrue(last(SendMessage.class).getText().startsWith("АКА: Петренко Петро\nВведіть ПІБ АО:"));
        when(service.search("Іва", 0)).thenReturn(List.of(ao));
        send("@local_test_bot Іва", null);
        var pick = buttons().getKeyboard().getFirst().getFirst();
        assertEquals(ao.getFullName(), pick.getText());
        click(lastSentId, pick.getCallbackData());
        assertEquals("🔴 АКА · 0 — Петренко Петро\n🔵 АО · 0 — Іваненко Іван", last(SendMessage.class).getText());
        return lastSentId;
    }

    @Test
    void scoresFromBothColumnsAndCommitsConfirmedBoutOnlyOnce() {
        int menu = selectOpponents();
        var rows = buttons().getKeyboard();
        int[] totals = {0, 0};
        int[] points = {9, 4, 1};
        for (int row = 0; row < 6; row++) {
            for (int side = 0; side < 2; side++) {
                click(menu, rows.get(row).get(side).getCallbackData());
                totals[side] += points[row % 3] * (row < 3 ? 1 : -1);
                assertEquals("🔴 АКА · " + totals[0] + " — Петренко Петро\n🔵 АО · " + totals[1] + " — Іваненко Іван",
                        last(EditMessageText.class).getText());
            }
        }
        click(menu, rows.get(0).getFirst().getCallbackData());
        click(menu, rows.getLast().getFirst().getCallbackData());
        assertTrue(last(SendMessage.class).getText().startsWith("Завершити бій і зарахувати бали?\n\n🔴 АКА · 9"));
        click(lastSentId, buttons().getKeyboard().getFirst().getFirst().getCallbackData());
        verify(service, never()).finish(anyInt(), anyInt(), anyInt(), anyInt());
        click(menu, "finish");
        int confirmation = lastSentId;
        String ok = buttons().getKeyboard().getFirst().getLast().getCallbackData();
        click(confirmation, ok);
        click(confirmation, ok);
        verify(service).finish(1, 9, 2, 0);
        assertTrue(last(SendMessage.class).getText().startsWith("Введіть ПІБ АКА:"));
    }

    @Test
    void cancellingBoutDiscardsScoresAndInvalidatesOldMenu() {
        int menu = selectOpponents();
        click(menu, "0+IPPON");
        click(menu, "cancel");
        click(menu, "finish");
        assertTrue(last(SendMessage.class).getText().startsWith("Введіть ПІБ АКА:"));
        verify(service, never()).finish(anyInt(), anyInt(), anyInt(), anyInt());
    }

    @Test
    void sendsPlainTextRankingPagesAndReturnsFromFinalOk() {
        var athlete = athlete(1, "Шаповалов Станіслав");
        var pages = RankingList.format(Collections.nCopies(120, athlete));
        when(service.results()).thenReturn(pages);
        send("Вивести результати", null);
        var messages = requests.stream().filter(SendMessage.class::isInstance).map(SendMessage.class::cast).toList();
        assertTrue(messages.size() > 1);
        assertEquals(pages, messages.stream().map(SendMessage::getText).toList());
        for (var msg : messages) {
            assertNull(msg.getEntities());
            assertNull(msg.getParseMode());
            if (msg != messages.getLast()) assertNull(msg.getReplyMarkup());
        }
        var ok = buttons().getKeyboard().getFirst().getFirst();
        assertEquals("ОК", ok.getText());
        int ranking = lastSentId;
        click(ranking, ok.getCallbackData());
        assertTrue(last(SendMessage.class).getText().startsWith("Введіть ПІБ АКА:"));
        assertEquals(ranking, last(EditMessageReplyMarkup.class).getMessageId());
    }
}
