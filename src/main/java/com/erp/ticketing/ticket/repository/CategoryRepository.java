package com.erp.ticketing.ticket.repository;

import com.erp.ticketing.ticket.model.Category;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CategoryRepository extends JpaRepository<Category, Long> {

    List<Category> findByTicketType_Id(Long typeId);

    /** Top-level categories of a type that are offered for new tickets, in display order. */
    List<Category> findByTicketType_IdAndParentCategoryIsNullAndActiveTrueOrderBySortOrderAscNameAsc(Long typeId);

    /** Subcategories of a category that are offered for new tickets, in display order. */
    List<Category> findByParentCategory_IdAndActiveTrueOrderBySortOrderAscNameAsc(Long parentId);
}
