package by.slava_borisov.LispKitCompilerSECD.secd;

import by.slava_borisov.LispKitCompilerSECD.compiler.SecdCompiler;
import by.slava_borisov.LispKitCompilerSECD.model.LispValue;

import java.util.Scanner;

public class SecdConsole {

    public static void main(String[] args) {
        Scanner scanner = new Scanner(System.in);

        SecdCompiler compiler = new SecdCompiler();
        SecdMachine machine = new SecdMachine();

        System.out.println("Компилятор LispKit в команды SECD");
        System.out.println("Для выхода введите EXIT");
        System.out.println("Для прямого ввода команд используйте SECD перед программой");

        while (true) {
            System.out.print("\nВведите выражение LispKit: ");

            if (!scanner.hasNextLine()) {
                break;
            }

            String input = scanner.nextLine().trim();

            if (input.equalsIgnoreCase("EXIT")) {
                break;
            }

            try {
                String code;
                LispValue result;

                //при наличии префикса SECD выполняем машинные команды напрямую
                if (input.regionMatches(true, 0, "SECD ", 0, 5)) {
                    code = input.substring(5).trim();

                    result = machine.execute(code);
                } else {
                    //транслируем исходное выражение LispKit в машинные команды
                    code = compiler.compile(input);

                    System.out.println("\nСгенерированный код SECD:");
                    System.out.println(code);

                    //передаём машинный код и количество параметров функций для проверки при вызове
                    result = machine.execute(code, compiler.getFunctionArities());
                }

                System.out.println("\nРезультат: " + result);

            } catch (IllegalArgumentException | IllegalStateException | ArithmeticException exception) {

                System.out.println("\nОшибка: " + exception.getMessage());
            }
        }

        scanner.close();
    }
}