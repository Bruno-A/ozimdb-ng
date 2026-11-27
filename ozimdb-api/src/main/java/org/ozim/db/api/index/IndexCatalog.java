package org.ozim.db.api.index;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.ozim.db.api.schema.ClassId;

/**
 * An immutable snapshot of durable, class-independent index descriptors.
 *
 * <p>Construction is package-private until engine bootstrap introduces API-internal factories.
 * Every returned collection is immutable and remains valid after later catalog generations.</p>
 */
public final class IndexCatalog {

    private final List<IndexDescriptor> descriptors;
    private final Map<IndexId, IndexDescriptor> byId;

    IndexCatalog(Collection<IndexDescriptor> descriptors) {
        if (descriptors == null) {
            throw new IllegalArgumentException("Index descriptors cannot be null");
        }
        List<IndexDescriptor> copy = new ArrayList<>(descriptors.size());
        for (IndexDescriptor descriptor : descriptors) {
            if (descriptor == null) {
                throw new IllegalArgumentException("Index descriptor cannot be null");
            }
            copy.add(descriptor);
        }
        this.descriptors = List.copyOf(copy);
        Map<IndexId, IndexDescriptor> index = new HashMap<>();
        for (IndexDescriptor descriptor : copy) {
            if (index.putIfAbsent(descriptor.indexId(), descriptor) != null) {
                throw new IllegalArgumentException("Catalog Index IDs must be unique");
            }
        }
        this.byId = Map.copyOf(index);
    }

    /**
     * Returns every descriptor in snapshot order.
     *
     * @return an immutable list
     */
    public List<IndexDescriptor> all() {
        return descriptors;
    }

    /**
     * Returns the descriptors owned by one class in snapshot order.
     *
     * @param classId the non-null class identity
     * @return an immutable list
     * @throws IllegalArgumentException if {@code classId} is null
     */
    public List<IndexDescriptor> forClass(ClassId classId) {
        if (classId == null) {
            throw new IllegalArgumentException("Class ID cannot be null");
        }
        return descriptors.stream()
                .filter(descriptor -> descriptor.classId().equals(classId))
                .toList();
    }

    /**
     * Finds one descriptor by structural index identity.
     *
     * @param indexId the non-null index identity
     * @return the descriptor, if present
     * @throws IllegalArgumentException if {@code indexId} is null
     */
    public Optional<IndexDescriptor> find(IndexId indexId) {
        if (indexId == null) {
            throw new IllegalArgumentException("Index ID cannot be null");
        }
        return Optional.ofNullable(byId.get(indexId));
    }
}
