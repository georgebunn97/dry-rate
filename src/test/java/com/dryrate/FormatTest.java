package com.dryrate;

import static org.junit.Assert.assertEquals;
import org.junit.Test;

public class FormatTest
{
	@Test
	public void fullNumbers()
	{
		assertEquals("0", Format.number(0));
		assertEquals("345,678", Format.number(345_678));
		assertEquals("12,345,678", Format.number(12_345_678));
	}

	@Test
	public void compactNumbers()
	{
		assertEquals("0", Format.compact(0));
		assertEquals("950", Format.compact(950));
		assertEquals("1k", Format.compact(1_000));
		assertEquals("45.2k", Format.compact(45_230));
		assertEquals("99.9k", Format.compact(99_949));
		assertEquals("346k", Format.compact(345_678));
		assertEquals("999k", Format.compact(999_499));
		assertEquals("1m", Format.compact(999_500));
		assertEquals("2.35m", Format.compact(2_345_678));
		assertEquals("12.3m", Format.compact(12_345_678));
	}
}
