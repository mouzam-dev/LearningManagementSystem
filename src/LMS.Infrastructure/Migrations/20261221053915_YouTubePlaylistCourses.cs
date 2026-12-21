using Microsoft.EntityFrameworkCore.Migrations;

#nullable disable

namespace LMS.Infrastructure.Migrations
{
    /// <inheritdoc />
    public partial class YouTubePlaylistCourses : Migration
    {
        /// <inheritdoc />
        protected override void Up(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.AddColumn<string>(
                name: "YouTubeVideoId",
                table: "Lessons",
                type: "character varying(20)",
                maxLength: 20,
                nullable: true);

            migrationBuilder.AddColumn<string>(
                name: "YouTubePlaylistId",
                table: "Courses",
                type: "character varying(100)",
                maxLength: 100,
                nullable: true);

            migrationBuilder.CreateIndex(
                name: "IX_Lessons_ModuleId_YouTubeVideoId",
                table: "Lessons",
                columns: new[] { "ModuleId", "YouTubeVideoId" },
                unique: true);

            migrationBuilder.CreateIndex(
                name: "IX_Courses_TeacherId_YouTubePlaylistId",
                table: "Courses",
                columns: new[] { "TeacherId", "YouTubePlaylistId" },
                unique: true);
        }

        /// <inheritdoc />
        protected override void Down(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.DropIndex(
                name: "IX_Lessons_ModuleId_YouTubeVideoId",
                table: "Lessons");

            migrationBuilder.DropIndex(
                name: "IX_Courses_TeacherId_YouTubePlaylistId",
                table: "Courses");

            migrationBuilder.DropColumn(
                name: "YouTubeVideoId",
                table: "Lessons");

            migrationBuilder.DropColumn(
                name: "YouTubePlaylistId",
                table: "Courses");
        }
    }
}
