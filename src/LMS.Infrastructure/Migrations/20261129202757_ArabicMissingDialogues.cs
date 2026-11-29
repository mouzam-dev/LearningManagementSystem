using Microsoft.EntityFrameworkCore.Migrations;

#nullable disable

namespace LMS.Infrastructure.Migrations
{
    /// <inheritdoc />
    public partial class ArabicMissingDialogues : Migration
    {
        /// <inheritdoc />
        protected override void Up(MigrationBuilder migrationBuilder)
        {
            // 14 lessons got the dialogues they promised: drop those units' lessons (dialogue, vocab and
            // quiz rows cascade) so ArabicContentSeeder re-imports them on the next start. Units - and
            // learners' ArabicProgress, keyed by unit + lesson number - are kept.
            migrationBuilder.Sql("""
                DELETE FROM "ArabicLessons" WHERE "UnitId" IN
                ('b1u04','b1u09','b1u12','b2u01','b2u04','b2u05','b2u06','b2u07','b2u10','b2u11','b2u12','b4u02','b4u04','b4u05');
                """);
        }

        /// <inheritdoc />
        protected override void Down(MigrationBuilder migrationBuilder)
        {

        }
    }
}
