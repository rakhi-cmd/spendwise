package com.expensetracker.spendwise.restcontroller;

import java.math.BigDecimal;
import java.security.Principal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Year;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import java.util.List;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.expensetracker.spendwise.dto.ExpenseReportDto;
import com.expensetracker.spendwise.model.Expense;
import com.expensetracker.spendwise.model.User;
import com.expensetracker.spendwise.repository.ExpenseRepository;
import com.expensetracker.spendwise.response.CustomJsonResponse;
import com.expensetracker.spendwise.response.CustomStatus;
import com.expensetracker.spendwise.service.AnnualReportPdfService;
import com.expensetracker.spendwise.service.MonthlyReportPdfService;
import com.lowagie.text.DocumentException;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;


@RestController
@RequestMapping("/api/reports")
public class ReportsRestController {
	
	@Autowired
	private ExpenseRepository expenseRepository;
	
	@Autowired
	private MonthlyReportPdfService monthlyReportPdfService;
	
	@Autowired
	private AnnualReportPdfService annualReportPdfService;
	
	private static final Logger logger = LoggerFactory.getLogger(ReportsRestController.class);
	private static final ZoneId ZONE = ZoneId.systemDefault();
	
	@GetMapping("/monthly")
	public ResponseEntity<CustomJsonResponse> monthlyExpenseReport(@RequestParam("month") int month, 
			@RequestParam("year") int year, Authentication auth) {
		logger.info("Monthly report data requested for {}-{}", year, month);
		
		if (month < 1 || month > 12 || year < 2000 || year > Year.now().getValue() + 1) {
			return ResponseEntity.badRequest().body(new CustomJsonResponse(null,
					"Invalid month or year", CustomStatus.ERROR_CODE, CustomStatus.ERROR));
		}
		User loggedInUser = (User) auth.getPrincipal();
		try {
			System.out.println("Logged in user name : "+loggedInUser.getName());
			YearMonth ym = YearMonth.of(year, month);
			Date start = Date.from(ym.atDay(1).atStartOfDay(ZONE).toInstant());
			Date end = Date.from(ym.plusMonths(1).atDay(1).atStartOfDay(ZONE).toInstant());
			
			List<ExpenseReportDto> rows = expenseRepository
					.findMonthlyExpenses(loggedInUser.getName(), start, end)
					.stream()
					.map(this::toDto)
					.collect(Collectors.toList());
			
			return ResponseEntity.ok(new CustomJsonResponse(rows,
					CustomStatus.SUCCESS_MSG, CustomStatus.OK_CODE, CustomStatus.OK));
		} catch (Exception e) {
			logger.error("Failed to load monthly report for {} ({}-{})", loggedInUser.getName(), year, month, e);
			return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(new CustomJsonResponse(null,
					CustomStatus.ERROR_MSG, CustomStatus.ERROR_CODE, CustomStatus.ERROR));
		}
	}
	
	@GetMapping("/yearly")
	public ResponseEntity<CustomJsonResponse> annualExpenseReport(@RequestParam("year") String year, Authentication auth){
		
		logger.info("Yearly report data requested for {}", year);
		Integer intYear = Integer.parseInt(year);
		if(intYear < 2000 || intYear > Year.now(ZONE).getValue()+1) {
			return ResponseEntity.badRequest().body(new CustomJsonResponse(null,
                    "Invalid year", CustomStatus.ERROR_CODE, CustomStatus.ERROR));
		}
		User loggedInUser = (User) auth.getPrincipal();
		
		try {
			LocalDate startDate = LocalDate.of(intYear, 1, 1);
	        LocalDate endDate = startDate.plusYears(1);
	        Date start = Date.from(startDate.atStartOfDay(ZONE).toInstant());
	        Date end = Date.from(endDate.atStartOfDay(ZONE).toInstant());
	        
	        List<ExpenseReportDto> rows = expenseRepository
	                .findMonthlyExpenses(loggedInUser.getName(), start, end)
	                .stream().map(this::toDto)
	                .collect(Collectors.toList());

	        return ResponseEntity.ok(new CustomJsonResponse(rows,CustomStatus.SUCCESS_MSG,CustomStatus.OK_CODE,CustomStatus.OK));
		} catch (Exception e) {
			logger.error("Failed to load yearly report for {} ({})",loggedInUser.getName(),year,e);

	        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(
	                new CustomJsonResponse(null, CustomStatus.ERROR_MSG, CustomStatus.ERROR_CODE, CustomStatus.ERROR)
	        );
		}
	}
	
	@GetMapping("/monthly/export/pdf")
	public ResponseEntity<byte[]> exportMonthlyReportPdf(@RequestParam int month, @RequestParam int year, Authentication auth)
	throws DocumentException{
		 // Validate month and year
			if (month < 1 || month > 12 || year < 2000 || year > Year.now().getValue() + 1) {

				throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid month or year");
			}
			// Get logged-in user
			User loggedInUser = (User) auth.getPrincipal();
			// Calculate selected month date range
			YearMonth yearMonth = YearMonth.of(year, month);
			Date start = Date.from(yearMonth.atDay(1).atStartOfDay(ZoneId.systemDefault()).toInstant());
			Date end = Date.from(yearMonth.plusMonths(1).atDay(1).atStartOfDay(ZoneId.systemDefault()).toInstant());
			// Fetch monthly expenses
			List<Expense> expenses = expenseRepository.findMonthlyExpenses(loggedInUser.getName(), start, end);
			// Convert expenses into DTOs
			List<ExpenseReportDto> reportData = expenses.stream().map(this::toDto).toList();
			// Generate PDF
			byte[] pdfData = monthlyReportPdfService.generateMonthlyReport(reportData, loggedInUser.getName(), month, year);
			// Generate filename
			String filename = "SpendWise_Monthly_Report_" + yearMonth.format(DateTimeFormatter.ofPattern("MMMM_yyyy")) + ".pdf";
			// Set response headers
			HttpHeaders headers = new HttpHeaders();
			headers.setContentType(MediaType.APPLICATION_PDF);
			headers.setContentDisposition(ContentDisposition.attachment().filename(filename).build());
			headers.setContentLength(pdfData.length);
			return new ResponseEntity<>(pdfData, headers, HttpStatus.OK);
	}
	
	@GetMapping("/yearly/export/pdf")
	public ResponseEntity<byte[]> exportAnnualReportPdf(@RequestParam int year, Authentication auth) throws DocumentException{
		logger.info("Yearly pdf export is called..");
		// Validate selected year.
		if (year < 2000 || year > Year.now().getValue() + 1) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid report year");
		}

		// Get logged-in user.
		User loggedInUser = (User) auth.getPrincipal();

		// Calculate annual date range.
		Year yearValue = Year.of(year);

		Date start = Date.from(yearValue.atDay(1).atStartOfDay(ZoneId.systemDefault()).toInstant());

		Date end = Date.from(yearValue.plusYears(1).atDay(1).atStartOfDay(ZoneId.systemDefault()).toInstant());

		// Fetch logged-in user's expenses.
		List<Expense> expenses = expenseRepository.findMonthlyExpenses(loggedInUser.getName(), start, end);

		// Convert entities to existing DTO.
		List<ExpenseReportDto> reportData = expenses.stream().map(this::toDto).toList();

		// Generate annual PDF.
		byte[] pdfData = annualReportPdfService.generateAnnualReport(reportData, loggedInUser.getName(), year);

		// Prepare download response.
		String filename = "SpendWise_Annual_Report_" + year + ".pdf";

		HttpHeaders headers = new HttpHeaders();

		headers.setContentType(MediaType.APPLICATION_PDF);

		headers.setContentDisposition(ContentDisposition.attachment().filename(filename).build());

		headers.setContentLength(pdfData.length);

		return new ResponseEntity<>(pdfData, headers, HttpStatus.OK);
	}
	
	private ExpenseReportDto toDto(Expense e) {
		LocalDate date = Instant.ofEpochMilli(e.getExpenseDate().getTime()).atZone(ZONE).toLocalDate();
 
		return new ExpenseReportDto(
				e.getExpenseId(),
				e.getTitle(),
				date.toString(),
				e.getCategory().getName(),                                      
				e.getSubcategory() != null ? e.getSubcategory().getName() : "-",
				e.getPaymentMethod() != null ? e.getPaymentMethod() : "Unknown",
				e.getAmount() != null ? e.getAmount() : BigDecimal.ZERO);
	}
}