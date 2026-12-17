package sync.source;

import sync.model.ProgramAccountUpdate;

@FunctionalInterface
public interface AccountUpdateListener {

    void onAccountUpdate(
            ProgramAccountUpdate update
    );
}
