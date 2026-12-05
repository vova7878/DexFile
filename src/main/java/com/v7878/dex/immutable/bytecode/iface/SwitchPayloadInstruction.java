package com.v7878.dex.immutable.bytecode.iface;

import com.v7878.collections.IndexedSet;
import com.v7878.dex.immutable.bytecode.SwitchElement;
import com.v7878.dex.immutable.bytecode.SwitchPayload;

public sealed interface SwitchPayloadInstruction
        extends PayloadInstruction permits SwitchPayload {
    IndexedSet<SwitchElement> getSwitchElements();
}
