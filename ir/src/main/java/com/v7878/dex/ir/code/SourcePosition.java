package com.v7878.dex.ir.code;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.TypeKind;

public final class SourcePosition extends PlainInstruction {
    // Это поле nullable потому что граф - не линейная последовательность инструкций,
    // и у одной позиции может быть несколько предшественников.
    // Такие точки имеют незвестные строку и файл, если информация предшественников не совпадает.
    // Мы также можем захотеть явно указать, что после данной позиции, строка неизвестна.
    // Это будет влиять на то, как эмиттит debug info ковертер в dex форму.
    // При переводе в линейную форму это означает, что позиция получит номер строки
    // от предшественника в линейной форме, который может быть абсолютно любым.
    // Строка под номером null, означает, что нам всё равно какой номер она получит.
    private Integer line;
    private String file;

    public SourcePosition(IRMethod owner) {
        super(owner);
    }

    public static SourcePosition of(IRMethod owner) {
        return new SourcePosition(owner);
    }

    @Override
    public boolean canThrow() {
        return false;
    }

    @Override
    public TypeKind kind() {
        return TypeKind.V;
    }

    public Integer line() {
        return line;
    }

    public void setLine(Integer line) {
        this.line = line;
    }

    public String file() {
        return file;
    }

    public void setFile(String file) {
        this.file = file;
    }
}
