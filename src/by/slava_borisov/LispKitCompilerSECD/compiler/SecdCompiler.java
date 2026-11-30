package by.slava_borisov.LispKitCompilerSECD.compiler;

import by.slava_borisov.LispKitCompilerSECD.ast.Ast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class SecdCompiler {

    private final Ast ast = new Ast();

    private final List<Integer> functionArities = new ArrayList<>();

    private static final Set<String> RESERVED = Set.of(
            "QUOTE", "ADD", "SUB", "MUL", "MULT",
            "DIV", "DIVE", "REM", "EQUAL", "LE", "LEQ",
            "CONS", "CAR", "CDR", "ATOM", "COND",
            "LAMBDA", "LET", "LETREC", "T", "F", "NIL"
    );

    /// ТРАНСЛЯЦИЯ
    public String compile(String input) {
        //очищаем информацию о параметрах функций предыдущей программы
        functionArities.clear();

        int root = ast.parseLispKit(input);

        List<String> code = new ArrayList<>();

        //трансляция выражения начинается с пустого списка имён
        compileExpression(root, List.of(), code);

        //добавляем команду завершения работы SECD-машины
        code.add("STOP");

        return "(" + String.join(" ", code) + ")";
    }

    /// Получение количества параметров скомпилированных функций
    public List<Integer> getFunctionArities() {
        //возвращаем копию списка, чтобы SECD-машина не изменяла данные компилятора
        return List.copyOf(functionArities);
    }

    //определение типа выражения и выбор соответствующего правила трансляции
    private void compileExpression(int address, List<List<String>> environment, List<String> code) {

        if (address == Ast.NIL) {
            throw new IllegalArgumentException("Пустой список необходимо записывать через QUOTE");
        }

        //если выражение является атомом, транслируем его как константу или переменную
        if (ast.isAtom(address)) {
            compileAtom(address, environment, code);
            return;
        }

        //получаем элементы выражения и определяем его первый элемент
        List<Integer> elements = ast.getElements(address);

        int first = elements.get(0);

        //первый элемент может быть выражением, возвращающим функцию
        if (!ast.isAtom(first)) {
            compileCall(elements, environment, code);
            return;
        }

        String operator = ast.getAtom(first).toUpperCase(Locale.ROOT);

        //выбор правила трансляции в зависимости от операции LispKit
        switch (operator) {
            case "QUOTE" -> compileQuote(elements, code);

            case "ADD", "SUB", "MUL", "DIVE", "REM", "LEQ", "CONS" ->
                    compileBinary(elements, environment, code, operator);

            //преобразование альтернативных названий операций в команды SECD
            case "MULT" -> compileBinary(elements, environment, code, "MUL");

            case "DIV" -> compileBinary(elements, environment, code, "DIVE");

            case "EQUAL" -> compileBinary(elements, environment, code, "EQ");

            case "LE" -> compileBinary(elements, environment, code, "LEQ");

            case "CAR", "CDR", "ATOM" ->
                    compileUnary(elements, environment, code, operator);

            case "COND" -> compileCond(elements, environment, code);

            case "LAMBDA" -> compileLambda(elements, environment, code);

            case "LET" -> compileLet(elements, environment, code, false);

            case "LETREC" -> compileLet(elements, environment, code, true);

            //если операция не встроенная, рассматриваем выражение как вызов функции
            default -> compileCall(elements, environment, code);
        }
    }

    /// Трансляция атомов: чисел, логических значений и переменных
    private void compileAtom(int address, List<List<String>> environment, List<String> code) {
        String value = ast.getAtom(address);

        String name = value.toUpperCase(Locale.ROOT);

        //константы загружаются непосредственно в стек командой LDC
        if (value.matches("-?\\d+") || name.equals("T") || name.equals("F") || name.equals("NIL")) {
            code.add("LDC");
            code.add(name);
            return;
        }

        //для переменной формируется команда LD с индексной парой (b m)
        code.add("LD");
        code.add(place(name, environment));
    }

    /// Поиск позиции переменной в списке имён
    private String place(String name, List<List<String>> environment) {

        //b — номер уровня окружения, m — позиция переменной на этом уровне
        for (int b = 0; b < environment.size(); b++) {
            int m = environment.get(b).indexOf(name);

            //поиск начинается с ближайшего окружения
            if (m != -1) {
                return "(" + b + " " + m + ")";
            }
        }

        throw new IllegalArgumentException("Неопределённая переменная: " + name);
    }

    /// QUOTE
    private void compileQuote(List<Integer> elements, List<String> code) {
        requireSize(elements, 2, "QUOTE");

        int address = elements.get(1);

        //константа передаётся непосредственно в качестве операнда команды LDC
        code.add("LDC");

        code.add(address == Ast.NIL ? "NIL" : ast.restore(address));
    }

    /// Трансляция бинарных операций
    private void compileBinary(List<Integer> elements, List<List<String>> environment,
                               List<String> code, String command) {

        requireSize(elements, 3, ast.getAtom(elements.get(0)));

        //для CONS сначала транслируется второй аргумент, затем первый,
        //поскольку голова создаваемого списка должна находиться на вершине стека
        if (command.equals("CONS")) {
            compileExpression(elements.get(2), environment, code);
            compileExpression(elements.get(1), environment, code);
        } else {
            //для остальных бинарных операций сохраняется порядок аргументов
            compileExpression(elements.get(1), environment, code);
            compileExpression(elements.get(2), environment, code);
        }

        //команда операции добавляется после команд вычисления аргументов
        code.add(command);
    }

    /// Трансляция унарных операций CAR, CDR и ATOM
    private void compileUnary(List<Integer> elements, List<List<String>> environment,
                              List<String> code, String command) {

        requireSize(elements, 2, command);

        //сначала транслируется аргумент, затем добавляется команда операции
        compileExpression(elements.get(1), environment, code);

        code.add(command);
    }

    /// COND: тр-я условного выражения в команды SEL и JOIN
    private void compileCond(List<Integer> elements, List<List<String>> environment, List<String> code) {
        requireSize(elements, 4, "COND");

        //формирование команд вычисления логического условия
        compileExpression(elements.get(1), environment, code);

        code.add("SEL");

        //формирование двух отдельных списков команд для истинной и ложной ветвей
        //join обеспечивает возврат к основной программе после выполнения ветви
        code.add(compileBlock(elements.get(2), environment, "JOIN"));
        code.add(compileBlock(elements.get(3), environment, "JOIN"));
    }

    /// LAMBDA - LDF
    private void compileLambda(List<Integer> elements, List<List<String>> environment, List<String> code) {
        requireSize(elements, 3, "LAMBDA");

        List<Integer> parameters = ast.getElements(elements.get(1));

        List<String> names = new ArrayList<>();

        //получение и проверка имён формальных параметров функции
        for (int parameter : parameters) {
            addName(parameter, names);
        }

        //параметры функции образуют новый уровень списка имён
        List<List<String>> extended = extendEnvironment(names, environment);

        //сохраняем количество формальных параметров перед трансляцией тела функции
        functionArities.add(names.size());

        code.add("LDF");

        //тело функции транслируется в расширенном окружении
        //rtn завершает выполнение функции и возвращает результат
        code.add(compileBlock(elements.get(2), extended, "RTN"));
    }

    /// Трансляция вызова пользовательской функции
    private void compileCall(List<Integer> elements, List<List<String>> environment, List<String> code) {

        //все элементы после первого являются аргументами функции
        List<Integer> arguments = elements.subList(1, elements.size());

        //формирование списка значений аргументов в стеке
        compileArguments(arguments, environment, code);

        //трансляция выражения, определяющего вызываемую функцию
        compileExpression(elements.get(0), environment, code);

        //ap запускает выполнение функции на SECD-машине
        code.add("AP");
    }

    /// LET и LETREC
    private void compileLet(List<Integer> elements, List<List<String>> environment,
                            List<String> code, boolean recursive) {

        String operator = recursive ? "LETREC" : "LET";

        if (elements.size() < 2) {
            throw new IllegalArgumentException(operator + ": отсутствует вычисляемое выражение");
        }

        List<String> names = new ArrayList<>();

        List<Integer> values = new ArrayList<>();

        //разбор локальных определений вида (имя выражение)
        for (int i = 2; i < elements.size(); i++) {

            List<Integer> binding = ast.getElements(elements.get(i));

            if (binding.size() != 2) {
                throw new IllegalArgumentException(operator + ": ожидается пара (имя выражение)");
            }

            //сохраняем имя переменной и адрес определяющего её выражения
            addName(binding.get(0), names);

            int value = binding.get(1);

            //согласно правилам трансляции LETREC должен содержать определения функций
            if (recursive && !isLambda(value)) {
                throw new IllegalArgumentException("LETREC: определение должно содержать LAMBDA");
            }

            values.add(value);
        }

        //локальные имена образуют новый уровень окружения
        List<List<String>> extended = extendEnvironment(names, environment);

        if (recursive) {
            //dum создаёт временное окружение для рекурсивных функций
            code.add("DUM");

            //определения LETREC транслируются в расширенном окружении,
            //чтобы функции могли обращаться к себе и друг к другу
            compileArguments(values, extended, code);
        } else {
            //определения LET транслируются в исходном окружении
            compileArguments(values, environment, code);
        }

        //количество локальных определений соответствует количеству параметров создаваемой функции
        functionArities.add(names.size());

        //вычисляемое выражение блока представляется как тело функции
        code.add("LDF");

        code.add(compileBlock(elements.get(1), extended, "RTN"));

        //для обычного блока используется AP, для рекурсивного — RAP
        code.add(recursive ? "RAP" : "AP");
    }

    /// Формирование списка аргументов функции в стеке
    private void compileArguments(List<Integer> arguments, List<List<String>> environment, List<String> code) {

        //начинаем построение списка аргументов с пустого списка NIL
        code.add("LDC");
        code.add("NIL");

        //аргументы транслируются справа налево,
        //чтобы после выполнения CONS сохранить их исходный порядок
        for (int i = arguments.size() - 1; i >= 0; i--) {
            compileExpression(arguments.get(i), environment, code);

            code.add("CONS");
        }
    }

    /// Формирование отдельного списка команд для тела функции или условной ветви
    private String compileBlock(int address, List<List<String>> environment, String lastCommand) {

        List<String> block = new ArrayList<>();

        compileExpression(address, environment, block);

        //добавление JOIN для условной ветви или RTN для тела функции
        block.add(lastCommand);

        return "(" + String.join(" ", block) + ")";
    }

    /// Расширение списка имён новым уровнем окружения
    private List<List<String>> extendEnvironment(List<String> names, List<List<String>> environment) {

        List<List<String>> extended = new ArrayList<>();

        //новый уровень добавляется в начало и получает индекс 0
        extended.add(names);
        extended.addAll(environment);

        return extended;
    }

    /// Проверка корректности имени переменной или параметра функции
    private void addName(int address, List<String> names) {
        if (!ast.isAtom(address)) {
            throw new IllegalArgumentException("Ожидалось имя переменной");
        }

        String name = ast.getAtom(address).toUpperCase(Locale.ROOT);

        //имя должно начинаться с буквы и не являться зарезервированным словом
        if (!name.matches("[A-Z][A-Z0-9]*") || RESERVED.contains(name)) {
            throw new IllegalArgumentException("Недопустимое имя переменной: " + name);
        }

        //запрещаем повторное объявление имени на одном уровне окружения
        if (names.contains(name)) {
            throw new IllegalArgumentException("Повторное объявление переменной: " + name);
        }

        names.add(name);
    }

    /// Проверка, является ли выражение определением функции LAMBDA
    private boolean isLambda(int address) {

        //определение функции должно быть непустым списком
        if (address == Ast.NIL || ast.isAtom(address)) {
            return false;
        }

        //первым элементом списка должно быть ключевое слово LAMBDA
        int first = ast.getElements(address).get(0);

        return ast.isAtom(first) && ast.getAtom(first).equalsIgnoreCase("LAMBDA");
    }

    private void requireSize(List<Integer> elements, int expected, String operator) {

        if (elements.size() < expected) {
            throw new IllegalArgumentException(operator + ": недостаточно аргументов");
        }

        if (elements.size() > expected) {
            throw new IllegalArgumentException(operator + ": лишние аргументы");
        }
    }
}