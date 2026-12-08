package com.expensetracker.spendwise.service;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Month;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

import org.springframework.stereotype.Service;

import com.expensetracker.spendwise.dto.ExpenseReportDto;
import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.BaseFont;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfPageEventHelper;
import com.lowagie.text.pdf.PdfWriter;

@Service
public class AnnualReportPdfService {
	
	// Color Palette
	private static final Color CHARCOAL = new Color(40,39,34);
	private static final Color GOLD = new Color(155, 131, 82);
	private static final Color IVORY = new Color(245, 241, 232);
	private static final Color LIGHT_GREY = new Color(248, 247, 244);
	private static final Color MID_GREY = new Color(115, 109, 94);
	private static final Color WHITE = Color.WHITE;
	
	// Fonts
	private static final Font BRAND_FONT = new Font(Font.HELVETICA, 19, Font.BOLD, CHARCOAL);
    private static final Font TITLE_FONT = new Font(Font.TIMES_ROMAN, 25, Font.NORMAL, CHARCOAL);
    private static final Font SECTION_FONT = new Font(Font.TIMES_ROMAN, 17, Font.BOLD, CHARCOAL);
    private static final Font BODY_FONT = new Font(Font.HELVETICA, 9, Font.NORMAL, CHARCOAL);
    private static final Font SMALL_FONT = new Font(Font.HELVETICA, 8, Font.NORMAL, MID_GREY);
    private static final Font LABEL_FONT = new Font(Font.HELVETICA, 8, Font.BOLD, MID_GREY);
    private static final Font VALUE_FONT = new Font(Font.HELVETICA, 15, Font.BOLD, CHARCOAL);
    private static final Font TABLE_HEADER_FONT = new Font(Font.HELVETICA, 8, Font.BOLD, WHITE);
    private static final Font TABLE_BODY_FONT = new Font(Font.HELVETICA, 8, Font.NORMAL, CHARCOAL);
    private static final Font TABLE_TOTAL_FONT = new Font(Font.HELVETICA, 9, Font.BOLD, CHARCOAL);
	
    // Generate Yearly Report
    
    public byte[] generateAnnualReport(List<ExpenseReportDto> expenses, String username, int year) throws DocumentException{
		ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
		Document document = new Document(PageSize.A4, 42, 42, 42, 42);
		try {
			PdfWriter writer = PdfWriter.getInstance(document, outputStream);
			writer.setPageEvent(new ReportFooter());
			document.open();
			List<ExpenseReportDto> reportData = expenses == null ? new ArrayList<>() : new ArrayList<>(expenses);
			// Sort transactions by date, newest first.
			reportData.sort(Comparator.comparing((ExpenseReportDto e) -> LocalDate.parse(e.getDate())).reversed());

			// Calculate annual figures.
			BigDecimal annualTotal = reportData.stream().map(e -> amountOrZero(e.getAmount())).reduce(BigDecimal.ZERO,
					BigDecimal::add);

			int transactionCount = reportData.size();

			BigDecimal monthlyAverage = annualTotal.divide(BigDecimal.valueOf(12), 2, java.math.RoundingMode.HALF_UP);

			// Calculate monthly totals and transaction counts.
			Map<Integer, BigDecimal> monthlyTotals = new LinkedHashMap<>();
			Map<Integer, Integer> monthlyCounts = new LinkedHashMap<>();

			for (int month = 1; month <= 12; month++) {
				monthlyTotals.put(month, BigDecimal.ZERO);
				monthlyCounts.put(month, 0);
			}

			for (ExpenseReportDto expense : reportData) {
				LocalDate date = LocalDate.parse(expense.getDate());
				int month = date.getMonthValue();
				monthlyTotals.put(month, monthlyTotals.get(month).add(amountOrZero(expense.getAmount())));
				monthlyCounts.put(month, monthlyCounts.get(month) + 1);
			}

			// Highest spending month.
			int highestMonth = 0;

			if (!reportData.isEmpty()) {
				highestMonth = monthlyTotals.entrySet().stream().max(Map.Entry.comparingByValue()).get().getKey();
			}

			// Category and subcategory totals.
			Map<String, BigDecimal> categoryTotals = new TreeMap<>();

			// Payment method totals.
			Map<String, BigDecimal> paymentTotals = new TreeMap<>();

			for (ExpenseReportDto expense : reportData) {

				String category = safeText(expense.getCategory());
				String subcategory = safeText(expense.getSubcategory());

				String categoryKey = category + "||" + subcategory;

				categoryTotals.merge(categoryKey, amountOrZero(expense.getAmount()), BigDecimal::add);

				String paymentMethod = safeText(expense.getPaymentMethod());

				paymentTotals.merge(paymentMethod, amountOrZero(expense.getAmount()), BigDecimal::add);
			}
			// PAGE 1: Annual summary.
			addCoverPage(document, username, year, annualTotal, transactionCount, monthlyAverage, highestMonth);

			// PAGE 2: Monthly summary.
			document.setPageSize(PageSize.A4);
			document.newPage();

			addMonthlySummary(document, year, monthlyTotals, monthlyCounts, annualTotal);

			// PAGE 3: Category and payment summary.
			document.newPage();

			addCategoryAndPaymentSummary(document, categoryTotals, paymentTotals);

			// PAGE 4 ONWARD: Landscape transaction register.
			document.setPageSize(PageSize.A4.rotate());
			document.setMargins(35, 35, 40, 40);
			document.newPage();

			addTransactionDetails(document, reportData, annualTotal, year);
		} finally {
			if (document.isOpen()) {
				document.close();
			}
		}
    	return outputStream.toByteArray();
    }
    private void addCategoryAndPaymentSummary(Document document, Map<String, BigDecimal> categoryTotals,
			Map<String, BigDecimal> paymentTotals) {
		addPageHeading(document, "Spending Breakdown", "CATEGORY, SUBCATEGORY AND PAYMENT ANALYSIS");

		addSectionTitle(document, "Category and Subcategory");

		PdfPTable categoryTable = new PdfPTable(3);
		categoryTable.setWidthPercentage(100);
		categoryTable.setWidths(new float[] { 3, 3, 2 });
		categoryTable.setSpacingBefore(10);

		addTableHeader(categoryTable, "CATEGORY");
		addTableHeader(categoryTable, "SUBCATEGORY");
		addTableHeader(categoryTable, "TOTAL");

		List<Map.Entry<String, BigDecimal>> sortedCategories = new ArrayList<>(categoryTotals.entrySet());

		sortedCategories.sort(Map.Entry.<String, BigDecimal>comparingByValue().reversed());

		int row = 0;

		for (Map.Entry<String, BigDecimal> entry : sortedCategories) {

			String[] names = entry.getKey().split("\\|\\|", 2);

			addTableCell(categoryTable, names[0], false, row % 2 == 0);

			addTableCell(categoryTable, names.length > 1 ? names[1] : "-", false, row % 2 == 0);

			addTableCell(categoryTable, formatAmount(entry.getValue()), true, row % 2 == 0);

			row++;
		}

		if (sortedCategories.isEmpty()) {
			addEmptyRow(categoryTable, 3, "No category expenses recorded.");
		}

		document.add(categoryTable);

		addSectionTitle(document, "Payment Method Summary");

		PdfPTable paymentTable = new PdfPTable(2);
		paymentTable.setWidthPercentage(100);
		paymentTable.setWidths(new float[] { 3, 2 });
		paymentTable.setSpacingBefore(10);

		addTableHeader(paymentTable, "PAYMENT METHOD");
		addTableHeader(paymentTable, "TOTAL EXPENSES");

		List<Map.Entry<String, BigDecimal>> sortedPayments = new ArrayList<>(paymentTotals.entrySet());

		sortedPayments.sort(Map.Entry.<String, BigDecimal>comparingByValue().reversed());

		row = 0;

		for (Map.Entry<String, BigDecimal> entry : sortedPayments) {

			addTableCell(paymentTable, entry.getKey(), false, row % 2 == 0);

			addTableCell(paymentTable, formatAmount(entry.getValue()), true, row % 2 == 0);

			row++;
		}

		if (sortedPayments.isEmpty()) {
			addEmptyRow(paymentTable, 2, "No payment records available.");
		}

		document.add(paymentTable);
		
	}
	private void addEmptyRow(PdfPTable table, int columns, String message) {
		PdfPCell cell = new PdfPCell(new Phrase(message, SMALL_FONT));

		cell.setColspan(columns);
		cell.setPadding(12);
		cell.setHorizontalAlignment(Element.ALIGN_CENTER);
		cell.setBackgroundColor(LIGHT_GREY);
		cell.setBorderColor(WHITE);

		table.addCell(cell);
		
	}
	private void addMonthlySummary(Document document, int year, Map<Integer, BigDecimal> monthlyTotals,
			Map<Integer, Integer> monthlyCounts, BigDecimal annualTotal) {
		addPageHeading(document, "Monthly Spending", "JANUARY – DECEMBER " + year);

		PdfPTable table = new PdfPTable(3);
		table.setWidthPercentage(100);
		table.setWidths(new float[] { 3, 2, 3 });
		table.setSpacingBefore(15);

		addTableHeader(table, "MONTH");
		addTableHeader(table, "TRANSACTIONS");
		addTableHeader(table, "TOTAL EXPENSES");

		for (int month = 1; month <= 12; month++) {

			String monthName = Month.of(month).getDisplayName(TextStyle.FULL, Locale.ENGLISH);

			addTableCell(table, monthName, false, month % 2 == 0);
			addTableCell(table, String.valueOf(monthlyCounts.get(month)), false, month % 2 == 0);

			addTableCell(table, formatAmount(monthlyTotals.get(month)), true, month % 2 == 0);
		}

		addTotalRow(table, "ANNUAL TOTAL",
				String.valueOf(monthlyCounts.values().stream().mapToInt(Integer::intValue).sum()),
				formatAmount(annualTotal));

		document.add(table);

		addParagraph(document,
				"Monthly average: "
						+ formatAmount(annualTotal.divide(BigDecimal.valueOf(12), 2, java.math.RoundingMode.HALF_UP)),
				BODY_FONT, 0);
	}

	private void addTotalRow(PdfPTable table, String label, String count, String amount) {
		PdfPCell labelCell = new PdfPCell(new Phrase(label, TABLE_TOTAL_FONT));

		PdfPCell countCell = new PdfPCell(new Phrase(count, TABLE_TOTAL_FONT));

		PdfPCell amountCell = new PdfPCell(new Phrase(amount, TABLE_TOTAL_FONT));

		for (PdfPCell cell : List.of(labelCell, countCell, amountCell)) {
			cell.setBackgroundColor(IVORY);
			cell.setBorderColor(IVORY);
			cell.setPadding(9);
		}

		countCell.setHorizontalAlignment(Element.ALIGN_CENTER);
		amountCell.setHorizontalAlignment(Element.ALIGN_RIGHT);

		table.addCell(labelCell);
		table.addCell(countCell);
		table.addCell(amountCell);
		
	}
	private void addTableCell(PdfPTable table, String text, boolean rightAlign, boolean alternate) {
		PdfPCell cell = new PdfPCell(
                new Phrase(text, TABLE_BODY_FONT)
        );

        cell.setBackgroundColor(alternate ? LIGHT_GREY : WHITE);
        cell.setBorderColor(new java.awt.Color(230, 226, 217));
        cell.setBorderWidth(0.5f);
        cell.setPadding(8);

        cell.setHorizontalAlignment(
                rightAlign ? Element.ALIGN_RIGHT : Element.ALIGN_LEFT
        );

        cell.setVerticalAlignment(Element.ALIGN_MIDDLE);

        table.addCell(cell);
		
	}
	private void addTableHeader(PdfPTable table, String text) {
		PdfPCell cell = new PdfPCell(new Phrase(text, TABLE_HEADER_FONT));

        cell.setBackgroundColor(CHARCOAL);
        cell.setPadding(9);
        cell.setBorderColor(CHARCOAL);
        cell.setHorizontalAlignment(Element.ALIGN_LEFT);

        table.addCell(cell);
		
	}
	private void addPageHeading(Document document, String title, String subtitle) {
		Paragraph heading = new Paragraph(title, SECTION_FONT);
        heading.setSpacingAfter(4);
        document.add(heading);

        Paragraph subheading = new Paragraph(subtitle, LABEL_FONT);
        subheading.setSpacingAfter(8);
        document.add(subheading);

        addHorizontalLine(document);
		
	}
	private void addCoverPage(Document document, String username, int year, BigDecimal total,
			int count, BigDecimal average, int highestMonth) {
		Paragraph brand = new Paragraph("SPENDWISE", BRAND_FONT);
		brand.setSpacingAfter(5);
		document.add(brand);

		addParagraph(document, "PERSONAL FINANCIAL REPORT", LABEL_FONT, 4);

		addHorizontalLine(document);

		Paragraph title = new Paragraph("Your Year in Review", TITLE_FONT);

		title.setSpacingBefore(28);
		title.setSpacingAfter(4);
		document.add(title);

		Paragraph yearText = new Paragraph(String.valueOf(year), new Font(Font.HELVETICA, 16, Font.BOLD, GOLD));

		yearText.setSpacingAfter(18);
		document.add(yearText);

		addParagraph(document, "Prepared for: " + safeText(username), BODY_FONT, 6);

		addParagraph(document, "A summary of your personal expenses and spending patterns.", SMALL_FONT, 25);

		addSectionTitle(document, "Annual Financial Summary");

		PdfPTable summaryTable = new PdfPTable(2);
		summaryTable.setWidthPercentage(100);
		summaryTable.setWidths(new float[] { 1, 1 });
		summaryTable.setSpacingBefore(12);

		addMetricCell(summaryTable, "TOTAL EXPENSES", formatAmount(total));

		addMetricCell(summaryTable, "TOTAL TRANSACTIONS", String.valueOf(count));

		addMetricCell(summaryTable, "MONTHLY AVERAGE", formatAmount(average));

		String highestMonthName = highestMonth == 0 ? "—"
				: Month.of(highestMonth).getDisplayName(TextStyle.FULL, Locale.ENGLISH);

		addMetricCell(summaryTable, "HIGHEST SPENDING MONTH", highestMonthName);

		document.add(summaryTable);

		addParagraph(document, "Report overview", SECTION_FONT, 10);

		addParagraph(document, "This report presents your annual expense summary, "
				+ "monthly spending totals, category and payment " + "breakdowns, and detailed transaction records.",
				BODY_FONT, 8);

		addParagraph(document,
				"All amounts are calculated from the expenses recorded " + "for the selected calendar year.",
				SMALL_FONT, 0);

	}
	private void addMetricCell(PdfPTable table, String label, String value) {
		PdfPCell cell = new PdfPCell();
        cell.setBackgroundColor(IVORY);
        cell.setBorderColor(IVORY);
        cell.setPadding(14);

        Paragraph labelParagraph = new Paragraph(label, LABEL_FONT);
        labelParagraph.setSpacingAfter(7);

        Paragraph valueParagraph = new Paragraph(value, VALUE_FONT);

        cell.addElement(labelParagraph);
        cell.addElement(valueParagraph);

        table.addCell(cell);
		
	}
	private String formatAmount(BigDecimal amount) {
		return "INR " + amountOrZero(amount)
        .setScale(2, java.math.RoundingMode.HALF_UP)
        .toPlainString();
	}
	private void addSectionTitle(Document document, String title) {
		Paragraph paragraph = new Paragraph(title, SECTION_FONT);
        paragraph.setSpacingBefore(20);
        paragraph.setSpacingAfter(5);

        document.add(paragraph);
		
	}
	private void addHorizontalLine(Document document) {
		PdfPTable line = new PdfPTable(1);
        line.setWidthPercentage(100);

        PdfPCell cell = new PdfPCell(new Phrase(""));
        cell.setBorder(Rectangle.BOTTOM);
        cell.setBorderColor(GOLD);
        cell.setBorderWidth(1);
        cell.setFixedHeight(4);

        line.addCell(cell);
        line.setSpacingAfter(12);

        document.add(line);
		
	}
	private void addParagraph(Document document, String text, Font font, float spacingAfter) {
		Paragraph paragraph = new Paragraph(text, font);
        paragraph.setSpacingAfter(spacingAfter);

        document.add(paragraph);
		
	}
	private BigDecimal amountOrZero(BigDecimal amount) {
		return amount == null ? BigDecimal.ZERO : amount;
	}
	private String safeText(String value) {
		return value == null || value.isBlank() ? "-" : value;
	}
	private void addTransactionDetails(Document document, List<ExpenseReportDto> expenses, BigDecimal annualTotal, int year) {
		addPageHeading(document, "Expense Transactions", "ANNUAL TRANSACTION REGISTER · " + year);

		PdfPTable table = new PdfPTable(6);
		table.setWidthPercentage(100);

		table.setWidths(new float[] { 1.7f, 3.2f, 2.2f, 2.2f, 1.8f, 1.8f });

		table.setHeaderRows(1);
		table.setSpacingBefore(12);

		addTableHeader(table, "DATE");
		addTableHeader(table, "DESCRIPTION");
		addTableHeader(table, "CATEGORY");
		addTableHeader(table, "SUBCATEGORY");
		addTableHeader(table, "PAYMENT");
		addTableHeader(table, "AMOUNT");

		int row = 0;

		for (ExpenseReportDto expense : expenses) {
			boolean alternate = row % 2 == 0;
			addTableCell(table, safeText(expense.getDate()), false, alternate);
			addTableCell(table, safeText(expense.getTitle()), false, alternate);
			addTableCell(table, safeText(expense.getCategory()), false, alternate);
			addTableCell(table, safeText(expense.getSubcategory()), false, alternate);
			addTableCell(table, safeText(expense.getPaymentMethod()), false, alternate);
			addTableCell(table, formatAmount(expense.getAmount()), true, alternate);
			row++;
		}

		if (expenses.isEmpty()) {
			addEmptyRow(table, 6, "No expenses recorded for this year.");
		}

		PdfPCell totalLabel = new PdfPCell(new Phrase("ANNUAL TOTAL", TABLE_TOTAL_FONT));

		totalLabel.setColspan(5);
		totalLabel.setBackgroundColor(IVORY);
		totalLabel.setPadding(9);
		totalLabel.setHorizontalAlignment(Element.ALIGN_RIGHT);
		totalLabel.setBorderColor(IVORY);

		table.addCell(totalLabel);

		PdfPCell totalAmount = new PdfPCell(new Phrase(formatAmount(annualTotal), TABLE_TOTAL_FONT));

		totalAmount.setBackgroundColor(IVORY);
		totalAmount.setPadding(9);
		totalAmount.setHorizontalAlignment(Element.ALIGN_RIGHT);
		totalAmount.setBorderColor(IVORY);
		table.addCell(totalAmount);
		document.add(table);
		
	}
	public static class ReportFooter extends PdfPageEventHelper{
    	private final BaseFont baseFont;
    	public ReportFooter() {
    		try {
                baseFont = BaseFont.createFont(BaseFont.HELVETICA, BaseFont.WINANSI, BaseFont.NOT_EMBEDDED);
            } catch (Exception e) {
                throw new IllegalStateException("Unable to initialize PDF footer font.", e);
            }
		}
    	@Override
        public void onEndPage(PdfWriter writer, Document document) {
            PdfPTable footer = new PdfPTable(2);
            footer.setTotalWidth(
                    document.right() - document.left()
            );

            try {
                PdfPCell left = new PdfPCell(new Phrase("SPENDWISE  |  ANNUAL EXPENSE REPORT", new Font(Font.HELVETICA, 7, Font.NORMAL, MID_GREY)));
                left.setBorder(Rectangle.TOP);
                left.setBorderColor(GOLD);
                left.setPaddingTop(7);

                PdfPCell right = new PdfPCell(
                        new Phrase(
                                "Page " + writer.getPageNumber(),
                                new Font(Font.HELVETICA, 7, Font.NORMAL, MID_GREY)
                        )
                );

                right.setHorizontalAlignment(Element.ALIGN_RIGHT);
                right.setBorder(Rectangle.TOP);
                right.setBorderColor(GOLD);
                right.setPaddingTop(7);

                footer.addCell(left);
                footer.addCell(right);

                footer.writeSelectedRows(
                        0, -1,
                        document.left(),
                        document.bottom() - 12,
                        writer.getDirectContent()
                );

            } catch (Exception e) {
                throw new IllegalStateException(
                        "Unable to render PDF footer.", e
                );
            }
        }
    }
}
