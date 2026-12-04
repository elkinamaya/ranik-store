package co.ranikstore.customers.service;

import co.ranikstore.customers.persistence.Customer;
import co.ranikstore.customers.persistence.CustomerRepository;
import co.ranikstore.customers.service.exception.CustomerNotFoundException;
import co.ranikstore.customers.service.exception.InvalidCustomerDataException;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import jakarta.persistence.criteria.Predicate;

@Service
public class CustomerService {

    private final CustomerRepository customers;

    public CustomerService(CustomerRepository customers) {
        this.customers = customers;
    }

    @Transactional
    public Customer create(CustomerData data) {
        NormalizedCustomer normalized = normalize(data);
        return customers.saveAndFlush(new Customer(
                normalized.name(),
                normalized.phoneNormalized(),
                normalized.phoneDisplay(),
                normalized.email(),
                normalized.notes(),
                normalized.address(),
                normalized.city(),
                normalized.neighborhood()));
    }

    @Transactional(readOnly = true)
    public Customer getById(String id) {
        return customers.findById(requireId(id))
                .orElseThrow(() -> new CustomerNotFoundException(id));
    }

    @Transactional(readOnly = true)
    public Page<Customer> list(String search, Boolean active, Pageable pageable) {
        String normalizedSearch = normalizeSearch(search);
        String phoneDigits = normalizedSearch.replaceAll("[^0-9]", "");
        String namePattern = "%" + escapeLike(normalizedSearch.toLowerCase(Locale.ROOT)) + "%";
        String phonePattern = "%" + phoneDigits + "%";

        Specification<Customer> specification = (root, query, builder) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (!normalizedSearch.isBlank()) {
                Predicate byName = builder.like(
                        builder.lower(root.get("name")), namePattern, '\\');
                if (!phoneDigits.isBlank()) {
                    Predicate byPhone = builder.like(root.get("phoneNormalized"), phonePattern, '\\');
                    predicates.add(builder.or(byName, byPhone));
                } else {
                    predicates.add(byName);
                }
            }
            if (active != null) predicates.add(builder.equal(root.get("active"), active));
            return builder.and(predicates.toArray(Predicate[]::new));
        };
        return customers.findAll(specification, pageable);
    }

    @Transactional
    public Customer update(String id, CustomerData data) {
        Customer customer = getById(id);
        NormalizedCustomer normalized = normalize(data);
        customer.setName(normalized.name());
        customer.setPhoneNormalized(normalized.phoneNormalized());
        customer.setPhoneDisplay(normalized.phoneDisplay());
        customer.setEmail(normalized.email());
        customer.setNotes(normalized.notes());
        customer.setAddress(normalized.address());
        customer.setCity(normalized.city());
        customer.setNeighborhood(normalized.neighborhood());
        return customers.saveAndFlush(customer);
    }

    @Transactional
    public Customer setActive(String id, boolean active) {
        Customer customer = getById(id);
        customer.setActive(active);
        return customers.saveAndFlush(customer);
    }

    private NormalizedCustomer normalize(CustomerData data) {
        if (data == null || data.name() == null || data.phone() == null) {
            throw new InvalidCustomerDataException("El nombre y el teléfono del cliente son obligatorios.");
        }

        String name = normalizeText(data.name());
        if (name.isBlank()) {
            throw new InvalidCustomerDataException("El nombre del cliente es obligatorio.");
        }
        requireMaxLength(name, 160, "El nombre del cliente");

        String phoneDisplay = normalizeText(data.phone());
        requireMaxLength(phoneDisplay, 40, "El teléfono del cliente");
        String phoneNormalized = phoneDisplay.replaceAll("[\\s().-]", "");
        if (phoneNormalized.startsWith("00")) phoneNormalized = "+" + phoneNormalized.substring(2);
        String phoneDigits = phoneNormalized.startsWith("+") ? phoneNormalized.substring(1) : phoneNormalized;
        if (!phoneDigits.matches("[0-9]{7,15}")) {
            throw new InvalidCustomerDataException(
                    "El teléfono debe contener entre 7 y 15 dígitos y usar un formato válido.");
        }
        requireMaxLength(phoneNormalized, 30, "El teléfono normalizado");

        String email = normalizeOptionalText(data.email());
        requireMaxLength(email, 254, "El correo electrónico");
        String notes = normalizeOptionalFreeText(data.notes());
        String address = normalizeOptionalFreeText(data.address());
        String city = normalizeOptionalText(data.city());
        String neighborhood = normalizeOptionalText(data.neighborhood());
        requireMaxLength(address, 1000, "La dirección");
        requireMaxLength(city, 160, "La ciudad");
        requireMaxLength(neighborhood, 160, "El barrio");
        return new NormalizedCustomer(
                name, phoneNormalized, phoneDisplay, email, notes, address, city, neighborhood);
    }

    private String requireId(String id) {
        if (id == null || !id.matches("(?i)[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")) {
            throw new InvalidCustomerDataException("El identificador del cliente debe ser un UUID válido.");
        }
        return UUID.fromString(id).toString();
    }

    private static String normalizeText(String value) {
        return Normalizer.normalize(value, Normalizer.Form.NFKC).strip().replaceAll("(?U)\\s+", " ");
    }

    private static String normalizeOptionalText(String value) {
        if (value == null) return null;
        String normalized = normalizeText(value);
        return normalized.isEmpty() ? null : normalized;
    }

    private static String normalizeOptionalFreeText(String value) {
        if (value == null) return null;
        String normalized = Normalizer.normalize(value, Normalizer.Form.NFKC).strip();
        return normalized.isEmpty() ? null : normalized;
    }

    private static String normalizeSearch(String search) {
        if (search == null) return "";
        String normalized = normalizeText(search);
        requireMaxLength(normalized, 160, "El término de búsqueda");
        return normalized;
    }

    private static String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private static void requireMaxLength(String value, int maxLength, String label) {
        if (value != null && value.codePointCount(0, value.length()) > maxLength) {
            throw new InvalidCustomerDataException(label + " supera el máximo de " + maxLength + " caracteres.");
        }
    }

    private record NormalizedCustomer(
            String name, String phoneNormalized, String phoneDisplay, String email, String notes,
            String address, String city, String neighborhood) {
    }

    public record CustomerData(
            String name,
            String phone,
            String email,
            String notes,
            String address,
            String city,
            String neighborhood) {
        public CustomerData(String name, String phone, String email, String notes) {
            this(name, phone, email, notes, null, null, null);
        }
    }
}
