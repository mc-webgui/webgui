package land.webgui.compat;

import com.mojang.brigadier.arguments.ArgumentType;

/**
 * The argument types the commands are built from.
 *
 * <p>Brigadier's own up to 26.3. From 26.4 the game refuses them when the commands are built
 * and takes only its own wrappers, which keep Brigadier's names. Reading a parsed value back
 * is unchanged, so {@code StringArgumentType.getString} and the like stay as they are.
 */
public final class Args {

    private Args() {
    }

    public static ArgumentType<String> word() {
        //? if >26.3 {
        /*return net.minecraft.commands.arguments.StringArgument.word();
        *///? } else {
        return com.mojang.brigadier.arguments.StringArgumentType.word();
        //? }
    }

    public static ArgumentType<String> string() {
        //? if >26.3 {
        /*return net.minecraft.commands.arguments.StringArgument.string();
        *///? } else {
        return com.mojang.brigadier.arguments.StringArgumentType.string();
        //? }
    }

    public static ArgumentType<String> greedyString() {
        //? if >26.3 {
        /*return net.minecraft.commands.arguments.StringArgument.greedyString();
        *///? } else {
        return com.mojang.brigadier.arguments.StringArgumentType.greedyString();
        //? }
    }

    public static ArgumentType<Boolean> bool() {
        //? if >26.3 {
        /*return net.minecraft.commands.arguments.BooleanArgument.bool();
        *///? } else {
        return com.mojang.brigadier.arguments.BoolArgumentType.bool();
        //? }
    }

    public static ArgumentType<Integer> integer(int min, int max) {
        //? if >26.3 {
        /*return net.minecraft.commands.arguments.IntegerArgument.integer(min, max);
        *///? } else {
        return com.mojang.brigadier.arguments.IntegerArgumentType.integer(min, max);
        //? }
    }

    public static ArgumentType<Double> doubleArg(double min, double max) {
        //? if >26.3 {
        /*return net.minecraft.commands.arguments.DoubleArgument.doubleArg(min, max);
        *///? } else {
        return com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg(min, max);
        //? }
    }
}
