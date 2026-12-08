package com.vuhuutuan.Project.controller;

import com.vuhuutuan.Project.model.MatHang;
import com.vuhuutuan.Project.model.PurchaseOrder;
import com.vuhuutuan.Project.model.PurchaseOrderStatus;
import com.vuhuutuan.Project.model.Supplier;
import com.vuhuutuan.Project.model.SupplierProposal;
import com.vuhuutuan.Project.repository.MatHangRepository;
import com.vuhuutuan.Project.model.SessionUser;
import com.vuhuutuan.Project.config.SessionAuthInterceptor;
import com.vuhuutuan.Project.service.PurchasingService;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.time.LocalDate;

@Controller
@RequestMapping("/nhap-hang")
public class PurchasingController {
    @org.springframework.beans.factory.annotation.Autowired
    private com.vuhuutuan.Project.service.AuditService auditService;

    private static final int PURCHASE_ORDER_PAGE_SIZE = 10;

    private final PurchasingService purchasingService;
    private final MatHangRepository matHangRepository;
    private final com.vuhuutuan.Project.service.GoiYDatHangService goiYDatHangService;

    public PurchasingController(PurchasingService purchasingService, MatHangRepository matHangRepository,
                                com.vuhuutuan.Project.service.GoiYDatHangService goiYDatHangService) {
        this.purchasingService = purchasingService;
        this.matHangRepository = matHangRepository;
        this.goiYDatHangService = goiYDatHangService;
    }

    /** Gợi ý đặt hàng theo tốc độ bán: hàng nào sắp hết, nên đặt bao nhiêu, đặt ở nhà cung cấp nào. */
    @GetMapping("/goi-y")
    public String suggestions(
            @RequestParam(name = "ngay", defaultValue = "30") int salesDays,
            @RequestParam(name = "duTru", defaultValue = "14") int coverDays,
            HttpSession session,
            Model model
    ) {
        int days = Math.max(7, Math.min(180, salesDays));
        int cover = Math.max(3, Math.min(90, coverDays));
        var suggestions = goiYDatHangService.suggest(days, cover);
        model.addAttribute("ngay", days);
        model.addAttribute("duTru", cover);
        model.addAttribute("suggestions", suggestions);
        model.addAttribute("groups", goiYDatHangService.groupBySupplier(suggestions));
        model.addAttribute("urgentCount", suggestions.stream().filter(s -> s.isUrgent()).count());
        model.addAttribute("canCreateOrder", isAdmin(session) || isPurchasing(session));
        return "nhaphang/goiy";
    }

    @GetMapping("/nha-cung-cap")
    public String suppliers(Model model, HttpSession session) {
        populateSupplierPage(model, session);
        return "nhaphang/nhacungcap";
    }

    @GetMapping("/nha-cung-cap/{id}/sua")
    public String editSupplier(
            @PathVariable Long id,
            Model model,
            HttpSession session,
            RedirectAttributes redirectAttributes
    ) {
        try {
            Supplier supplier = purchasingService.findSupplier(id);
            SupplierForm form = new SupplierForm();
            form.setId(supplier.getId());
            form.setName(supplier.getName());
            form.setPhone(supplier.getPhone());
            form.setEmail(supplier.getEmail());
            form.setAddress(supplier.getAddress());
            populateSupplierPage(model, session);
            model.addAttribute("supplierForm", form);
            return "nhaphang/nhacungcap";
        } catch (java.util.NoSuchElementException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", exception.getMessage());
            return "redirect:/nhap-hang/nha-cung-cap";
        }
    }

    @PostMapping("/nha-cung-cap")
    public String createSupplier(
            @Valid @ModelAttribute("supplierForm") SupplierForm form,
            BindingResult bindingResult,
            Model model,
            HttpSession session,
            RedirectAttributes redirectAttributes
    ) {
        if (bindingResult.hasErrors()) {
            populateSupplierPage(model, session);
            return "nhaphang/nhacungcap";
        }
        Supplier supplier = new Supplier();
        supplier.setName(form.getName().trim());
        supplier.setPhone(form.getPhone());
        supplier.setEmail(form.getEmail());
        supplier.setAddress(form.getAddress());
        if (form.getId() == null) {
            purchasingService.createSupplier(supplier);
            redirectAttributes.addFlashAttribute("successMessage", "Đã thêm nhà cung cấp.");
        } else {
            try {
                purchasingService.updateSupplier(form.getId(), supplier);
                redirectAttributes.addFlashAttribute("successMessage", "Đã cập nhật nhà cung cấp.");
            } catch (java.util.NoSuchElementException exception) {
                redirectAttributes.addFlashAttribute("errorMessage", exception.getMessage());
            }
        }
        return "redirect:/nhap-hang/nha-cung-cap";
    }

    @PostMapping("/nha-cung-cap/de-xuat")
    public String proposeSupplier(
            @Valid @ModelAttribute("supplierProposalForm") SupplierProposalForm form,
            BindingResult bindingResult,
            Model model,
            HttpSession session,
            RedirectAttributes redirectAttributes
    ) {
        if (bindingResult.hasErrors()) {
            populateSupplierPage(model, session);
            return "nhaphang/nhacungcap";
        }
        SupplierProposal proposal = new SupplierProposal();
        proposal.setName(form.getName());
        proposal.setPhone(form.getPhone());
        proposal.setEmail(form.getEmail());
        proposal.setAddress(form.getAddress());
        purchasingService.createSupplierProposal(proposal, currentUsername(session));
        redirectAttributes.addFlashAttribute(
                "successMessage", "Đã gửi đề xuất nhà cung cấp để nhân viên mua hàng xem xét.");
        return "redirect:/nhap-hang/nha-cung-cap";
    }

    @PostMapping("/nha-cung-cap/de-xuat/{id}/duyet")
    public String approveSupplierProposal(
            @PathVariable Long id,
            HttpSession session,
            RedirectAttributes redirectAttributes
    ) {
        try {
            purchasingService.approveSupplierProposal(id, currentUsername(session));
            redirectAttributes.addFlashAttribute("successMessage", "Đã duyệt và thêm nhà cung cấp.");
        } catch (IllegalStateException | java.util.NoSuchElementException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", exception.getMessage());
        }
        return "redirect:/nhap-hang/nha-cung-cap";
    }

    @PostMapping("/nha-cung-cap/de-xuat/{id}/tu-choi")
    public String rejectSupplierProposal(
            @PathVariable Long id,
            HttpSession session,
            RedirectAttributes redirectAttributes
    ) {
        try {
            purchasingService.rejectSupplierProposal(id, currentUsername(session));
            redirectAttributes.addFlashAttribute("successMessage", "Đã từ chối đề xuất nhà cung cấp.");
        } catch (IllegalStateException | java.util.NoSuchElementException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", exception.getMessage());
        }
        return "redirect:/nhap-hang/nha-cung-cap";
    }

    @PostMapping("/nha-cung-cap/{id}/xoa")
    public String deleteSupplier(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        try {
            purchasingService.deleteSupplier(id);
            redirectAttributes.addFlashAttribute("successMessage",
                    "Đã xóa mềm nhà cung cấp; lịch sử phiếu nhập vẫn được giữ.");
        } catch (IllegalStateException | java.util.NoSuchElementException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", exception.getMessage());
        }
        return "redirect:/nhap-hang/nha-cung-cap";
    }

    private void populateSupplierPage(Model model, HttpSession session) {
        model.addAttribute("suppliers", purchasingService.findSuppliers());
        if (!model.containsAttribute("supplierForm")) {
            model.addAttribute("supplierForm", new SupplierForm());
        }
        if (!model.containsAttribute("supplierProposalForm")) {
            model.addAttribute("supplierProposalForm", new SupplierProposalForm());
        }
        if (isAdmin(session) || isPurchasing(session)) {
            model.addAttribute("supplierProposals", purchasingService.findSupplierProposals());
        } else if (isWarehouse(session)) {
            model.addAttribute("supplierProposals",
                    purchasingService.findSupplierProposals(currentUsername(session)));
        } else {
            model.addAttribute("supplierProposals", List.of());
        }
    }

    private boolean isAdmin(HttpSession session) {
        SessionUser user = getUser(session);
        return user != null && user.isAdmin();
    }

    private boolean isWarehouse(HttpSession session) {
        SessionUser user = getUser(session);
        return user != null && user.isWarehouse();
    }

    private boolean isPurchasing(HttpSession session) {
        SessionUser user = getUser(session);
        return user != null && user.isPurchasing();
    }

    private SessionUser getUser(HttpSession session) {
        return (SessionUser) session.getAttribute(SessionAuthInterceptor.SESSION_USER_ATTRIBUTE);
    }

    private String currentUsername(HttpSession session) {
        SessionUser user = getUser(session);
        return user == null ? "" : user.username();
    }

    @GetMapping
    public String purchaseOrders(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) LocalDate tuNgay,
            @RequestParam(required = false) LocalDate denNgay,
            @RequestParam(required = false) String trangThai,
            @RequestParam(defaultValue = "0") int page,
            Model model
    ) {
        String search = q == null ? "" : q.trim();
        String statusFilter = trangThai == null ? "" : trangThai.trim();
        boolean invalidFilter = false;
        if (!statusFilter.isEmpty()
                && !statusFilter.equals(PurchaseOrderStatus.DRAFT.name())
                && !statusFilter.equals(PurchaseOrderStatus.PARTIALLY_RECEIVED.name())
                && !statusFilter.equals(PurchaseOrderStatus.RECEIVED.name())) {
            model.addAttribute("errorMessage", "Trạng thái lọc không hợp lệ.");
            invalidFilter = true;
        }
        if (tuNgay != null && denNgay != null && tuNgay.isAfter(denNgay)) {
            model.addAttribute("errorMessage", "Từ ngày phải trước hoặc bằng đến ngày.");
            invalidFilter = true;
        }

        Long purchaseOrderId = null;
        if (!search.isEmpty()) {
            try {
                purchaseOrderId = Long.valueOf(search);
            } catch (NumberFormatException ignored) {
                // Non-numeric searches are matched against supplier names.
            }
        }
        String supplierName = search.isEmpty() ? null : "%" + search.toLowerCase(Locale.ROOT) + "%";
        PurchaseOrderStatus status = statusFilter.isEmpty() || invalidFilter
                ? null : PurchaseOrderStatus.valueOf(statusFilter);
        int requestedPage = Math.max(0, page);
        int currentPage = 0;
        int totalPages = 1;
        long totalOrders = 0;
        List<PurchaseOrder> pageOrders = List.of();
        if (!invalidFilter) {
            Page<PurchaseOrder> orderPage = purchasingService.searchPurchaseOrders(
                    purchaseOrderId,
                    supplierName,
                    tuNgay == null ? null : tuNgay.atStartOfDay(),
                    denNgay == null ? null : denNgay.plusDays(1).atStartOfDay(),
                    status,
                    PageRequest.of(requestedPage, PURCHASE_ORDER_PAGE_SIZE,
                            Sort.by(Sort.Direction.DESC, "createdAt"))
            );
            totalPages = Math.max(1, orderPage.getTotalPages());
            currentPage = Math.min(requestedPage, totalPages - 1);
            if (currentPage != requestedPage) {
                orderPage = purchasingService.searchPurchaseOrders(
                        purchaseOrderId,
                        supplierName,
                        tuNgay == null ? null : tuNgay.atStartOfDay(),
                        denNgay == null ? null : denNgay.plusDays(1).atStartOfDay(),
                        status,
                        PageRequest.of(currentPage, PURCHASE_ORDER_PAGE_SIZE,
                                Sort.by(Sort.Direction.DESC, "createdAt"))
                );
            }
            totalOrders = orderPage.getTotalElements();
            pageOrders = orderPage.getContent();
        }
        int pageStart = totalOrders == 0 ? 0 : currentPage * PURCHASE_ORDER_PAGE_SIZE + 1;
        int pageEnd = (int) Math.min((long) (currentPage + 1) * PURCHASE_ORDER_PAGE_SIZE, totalOrders);
        model.addAttribute("purchaseOrders", pageOrders);
        model.addAttribute("q", search);
        model.addAttribute("tuNgay", tuNgay);
        model.addAttribute("denNgay", denNgay);
        model.addAttribute("trangThai", statusFilter);
        model.addAttribute("currentPage", currentPage);
        model.addAttribute("totalPages", totalPages);
        model.addAttribute("totalOrders", totalOrders);
        model.addAttribute("pageStart", pageStart);
        model.addAttribute("pageEnd", pageEnd);
        model.addAttribute("today", LocalDate.now());
        return "nhaphang/danhsach";
    }

    @GetMapping("/tao")
    public String createForm(
            @RequestParam(name = "nhaCungCap", required = false) Long supplierId,
            @RequestParam(name = "sp", required = false) List<Long> productIds,
            @RequestParam(name = "sl", required = false) List<String> quantities,
            @RequestParam(name = "dv", required = false) List<String> units,
            @RequestParam(name = "gia", required = false) List<String> costs,
            Model model
    ) {
        PurchaseOrderForm form = new PurchaseOrderForm();
        form.setSupplierId(supplierId);
        // Điền sẵn từ trang gợi ý đặt hàng.
        if (productIds != null && !productIds.isEmpty()) {
            List<PurchaseOrderLineForm> lines = new ArrayList<>();
            for (int i = 0; i < productIds.size(); i++) {
                PurchaseOrderLineForm line = new PurchaseOrderLineForm();
                line.setProductId(productIds.get(i));
                line.setQuantity(parseDecimal(quantities, i));
                line.setUnit(units != null && i < units.size() ? units.get(i) : null);
                java.math.BigDecimal cost = parseDecimal(costs, i);
                line.setUnitCost(cost == null ? null : cost.doubleValue());
                lines.add(line);
            }
            form.setLines(lines);
        }
        model.addAttribute("purchaseOrderForm", form);
        addPurchaseFormOptions(model);
        return "nhaphang/form";
    }

    private static java.math.BigDecimal parseDecimal(List<String> values, int index) {
        if (values == null || index >= values.size() || values.get(index) == null || values.get(index).isBlank()) {
            return null;
        }
        try {
            return new java.math.BigDecimal(values.get(index).trim());
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    @PostMapping
    public String create(
            @ModelAttribute("purchaseOrderForm") PurchaseOrderForm form,
            HttpSession session,
            Model model,
            RedirectAttributes redirectAttributes
    ) {
        try {
            Long creatorId = purchasingService.findAccountId(currentUsername(session));
            var purchaseOrder = purchasingService.createDraft(
                    form.getSupplierId(), creatorId, form.getExpectedDeliveryDate(),
                    form.getPaymentTerms(), form.getLines());
            auditService.log("Lập đơn đặt hàng", "Phiếu nhập " + purchaseOrder.getId(),
                    purchaseOrder.getSupplier().getName() + ", " + purchaseOrder.getLines().size() + " mặt hàng, "
                            + com.vuhuutuan.Project.service.AuditService.vnd(purchaseOrder.getTotalCost()));
            redirectAttributes.addFlashAttribute("successMessage",
                    "Đã tạo phiếu nhập ở trạng thái chờ nhận hàng.");
            return "redirect:/nhap-hang/" + purchaseOrder.getId();
        } catch (IllegalArgumentException exception) {
            model.addAttribute("errorMessage", exception.getMessage());
            addPurchaseFormOptions(model);
            return "nhaphang/form";
        }
    }

    @GetMapping("/{id}")
    public String detail(
            @PathVariable Long id,
            Model model,
            HttpSession session,
            RedirectAttributes redirectAttributes
    ) {
        try {
            model.addAttribute("purchaseOrder", purchasingService.findPurchaseOrder(id));
            model.addAttribute("canReceiveOrders", isAdmin(session) || isWarehouse(session));
            model.addAttribute("today", LocalDate.now());
            return "nhaphang/chitiet";
        } catch (java.util.NoSuchElementException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", exception.getMessage());
            return "redirect:/nhap-hang";
        }
    }

    @PostMapping("/{id}/nhan")
    public String receive(
            @PathVariable Long id,
            @RequestParam(required = false) List<Integer> receivedQuantities,
            RedirectAttributes redirectAttributes
    ) {
        try {
            purchasingService.receive(id, receivedQuantities);
            auditService.log("Nhận hàng", "Phiếu nhập " + id, null);
            redirectAttributes.addFlashAttribute("successMessage",
                    "Đã ghi nhận hàng thực nhận và cập nhật tồn kho theo lô.");
        } catch (IllegalArgumentException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", exception.getMessage());
        } catch (IllegalStateException | java.util.NoSuchElementException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", exception.getMessage());
        }
        return "redirect:/nhap-hang/" + id;
    }

    private void addPurchaseFormOptions(Model model) {
        PurchaseOrderForm form = (PurchaseOrderForm) model.getAttribute("purchaseOrderForm");
        if (form == null) {
            form = new PurchaseOrderForm();
            form.setLines(new ArrayList<>(List.of(new PurchaseOrderLineForm())));
            model.addAttribute("purchaseOrderForm", form);
        } else if (form.getLines() == null || form.getLines().isEmpty()) {
            form.setLines(new ArrayList<>(List.of(new PurchaseOrderLineForm())));
        }
        List<MatHang> products = matHangRepository.findByDeletedAtIsNullOrderByTenMatHangAsc();
        model.addAttribute("suppliers", purchasingService.findSuppliers());
        model.addAttribute("matHangs", products);
    }

}
