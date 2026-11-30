using Microsoft.EntityFrameworkCore.Migrations;

#nullable disable

namespace LMS.Infrastructure.Migrations
{
    /// <inheritdoc />
    public partial class ArabicUnit1PracticeDialogues : Migration
    {
        /// <inheritdoc />
        protected override void Up(MigrationBuilder migrationBuilder)
        {
            // Book 1 Unit 1 lessons 4-9 got practice dialogues: drop the unit's lessons so ArabicContentSeeder
            // re-imports them on the next start. Learners' ArabicProgress (unit + lesson number) is kept.
            migrationBuilder.Sql("""DELETE FROM "ArabicLessons" WHERE "UnitId" = 'b1u01';""");
        }

        /// <inheritdoc />
        protected override void Down(MigrationBuilder migrationBuilder)
        {

        }
    }
}
