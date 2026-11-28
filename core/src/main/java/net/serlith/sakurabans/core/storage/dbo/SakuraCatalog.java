package net.serlith.sakurabans.core.storage.dbo;

import org.jooq.Schema;
import org.jooq.impl.CatalogImpl;

import java.io.Serial;
import java.util.List;

public final class SakuraCatalog extends CatalogImpl {

    @Serial
    private static final long serialVersionUID = 1L;

    public SakuraCatalog() {
        super("");
    }

    @Override
    public List<Schema> getSchemas() {
        return List.of(SakuraTables.database());
    }
}
