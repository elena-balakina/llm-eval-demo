package demo;

import dev.langchain4j.agent.tool.Tool;
import dev.langchain4j.exception.ToolErrorVisibleToLlm;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.service.AiServices;
import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.tool.ToolArgumentsErrorHandler;
import dev.langchain4j.service.tool.ToolExecutionErrorHandler;

import java.util.Map;

// Приложение, которое мы тестируем: AI-сервис с системным промптом и тулом.
interface CapitalAssistant {

    @SystemMessage("Ты — географический справочник. Отвечай кратко и по-русски.")
    String chat(String userMessage);

    class CapitalTools {

        // Модель вызывает тул с английскими названиями («France»), даже когда
        // вопрос по-русски, — измерено на живом трафике. Без второго ключа справочник
        // молча не работает: модель отвечает из своей памяти, и по правильным
        // ответам никто не замечает, что тул мёртв
        private final Map<String, String> capitals = Map.ofEntries(
                Map.entry("Франция", "Париж"), Map.entry("France", "Париж"),
                Map.entry("Япония", "Токио"), Map.entry("Japan", "Токио"),
                Map.entry("Бразилия", "Бразилиа"), Map.entry("Brazil", "Бразилиа"),
                Map.entry("Италия", "Рим"), Map.entry("Italy", "Рим"),
                Map.entry("Россия", "Москва"), Map.entry("Russia", "Москва"),
                Map.entry("Узбекистан", "Ташкент"), Map.entry("Uzbekistan", "Ташкент"),
                Map.entry("Швеция", "Стокгольм"), Map.entry("Sweden", "Стокгольм"),
                Map.entry("Норвегия", "Осло"), Map.entry("Norway", "Осло"),
                Map.entry("Дания", "Копенгаген"), Map.entry("Denmark", "Копенгаген"),
                Map.entry("Португалия", "Лиссабон"), Map.entry("Portugal", "Лиссабон"),
                Map.entry("Индия", "Нью-Дели"), Map.entry("India", "Нью-Дели"),
                Map.entry("Казахстан", "Астана"), Map.entry("Kazakhstan", "Астана"),
                Map.entry("Киргизстан", "Бишкек"), Map.entry("Кыргызстан", "Бишкек"),
                Map.entry("Kyrgyzstan", "Бишкек"));

        // Справочник и golden dataset связаны: eval может спрашивать только то,
        // чему приложение обучено. Добавляете страну в датасет — добавьте её и сюда,
        // иначе приложение честно ответит «не знаю» (или модель выдаст столицу
        // из собственной памяти вопреки справочнику — уже недетерминированно),
        // и eval зафиксирует не то, что вы хотели измерить
        @Tool("Возвращает столицу указанной страны")
        String lookupCapital(String country) {
            // capitals.get(null) бросил бы NPE раньше проверки — эта Map не принимает null-ключи
            String capital = country == null ? null : capitals.get(country);
            if (capital == null) {
                throw ToolErrorVisibleToLlm.from("Не знаю столицу страны: " + country);
            }
            return capital;
        }
    }

    // Единственная точка сборки на всех — и моки, и live eval ходят через одного
    // и того же ассистента: иначе eval проверяет голую модель, а не приложение,
    // а моки и live расходятся между собой
    static CapitalAssistant create(ChatModel model) {
        return AiServices.builder(CapitalAssistant.class)
                .chatModel(model)
                .tools(new CapitalTools())
                // обработчик ошибок — всегда явно: дефолт отправляет модели сообщение
                // ЛЮБОГО исключения, включая внутренние детали приложения.
                // С явным handler'ом модели достаётся только то, что написано для неё
                // (ToolErrorVisibleToLlm), остальное роняет вызов — и заметно в тестах.
                .toolArgumentsErrorHandler(ToolArgumentsErrorHandler.sendExceptionMessageToLlm())
                .toolExecutionErrorHandler(ToolExecutionErrorHandler.failInvocationUnlessVisibleToLlm())
                .build();
    }
}
